package com.example.iknewit.auth.emailcode;

import com.example.iknewit.auth.TokenHasher;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.github.f4b6a3.ulid.UlidCreator;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 메일로 보내는 6자리 확인 코드의 발급과 확인. (email, purpose)당 코드는 하나이고 다시 보내면 이전 코드는 무효다.
 * - 코드는 10분 유효, 틀리면 횟수를 세서 5번째 실패부터 그 코드는 무효(새로 받아야 함)
 * - 같은 이메일·목적으로 60초 안에 다시 보내지 못하고, 1시간에 5번까지만 보낸다(메일 폭탄 방지)
 * - 코드는 해시(SHA-256(목적:이메일:코드))만 저장한다. 6자리라 해시만으로는 안전하지 않지만, 유효 시간과 시도 횟수로
 *   온라인 추측을 막고 DB가 새어도 10분 뒤에는 쓸모가 없다
 * 이메일은 호출하는 쪽이 정규화(Emails.normalize)해서 넘긴다.
 */
@Service
public class EmailCodeService {

	static final Duration CODE_LIFETIME = Duration.ofMinutes(10);
	static final int MAX_FAILED_ATTEMPTS = 5;
	static final Duration RESEND_INTERVAL = Duration.ofSeconds(60);
	static final Duration SEND_WINDOW = Duration.ofHours(1);
	static final int MAX_SENDS_PER_WINDOW = 5;

	private static final SecureRandom RANDOM = new SecureRandom();

	private final EmailCodeRepository repository;
	private final ApplicationEventPublisher eventPublisher;

	public EmailCodeService(EmailCodeRepository repository, ApplicationEventPublisher eventPublisher) {
		this.repository = repository;
		this.eventPublisher = eventPublisher;
	}

	/** 발송 결과. 보내지 않았으면 retryAfterSeconds 뒤에 다시 보낼 수 있다. */
	public record IssueResult(boolean sent, long retryAfterSeconds) {

		static IssueResult sentNow() {
			return new IssueResult(true, 0);
		}

		static IssueResult notSent(Duration wait) {
			long seconds = (wait.toMillis() + 999) / 1000;
			return new IssueResult(false, Math.max(1, seconds));
		}
	}

	/**
	 * 새 코드를 만들고 메일 발송을 예약한다(커밋 뒤 비동기 발송). 재발송 간격이나 시간당 횟수에 걸리면 보내지 않고 그 결과를
	 * 돌려준다. 예외로 거절할지(로그인한 사용자) 조용히 넘어갈지(가입 여부를 숨겨야 하는 공개 API)는 호출하는 쪽이 정한다.
	 */
	@Transactional
	public IssueResult issue(String email, EmailCodePurpose purpose) {
		Instant now = Instant.now();
		String code = newCode();
		String codeHash = hash(purpose, email, code);

		Optional<EmailCode> existing = repository.findForUpdate(email, purpose);
		if (existing.isEmpty()) {
			int inserted = repository.insertIfAbsent(UlidCreator.getMonotonicUlid().toString(), email, purpose.name(),
				codeHash, now.plus(CODE_LIFETIME), now);
			if (inserted == 1) {
				eventPublisher.publishEvent(new EmailCodeRequested(email, purpose, code));
				return IssueResult.sentNow();
			}
			// 동시에 처음 보낸 다른 요청이 먼저 만들었다. 그 행을 잠그고 재발송 규칙대로 처리한다
			existing = repository.findForUpdate(email, purpose);
		}
		EmailCode row = existing.orElseThrow(() -> new IllegalStateException("확인 코드 행이 없습니다."));

		Instant resendAt = row.getLastSentAt().plus(RESEND_INTERVAL);
		if (resendAt.isAfter(now)) {
			return IssueResult.notSent(Duration.between(now, resendAt));
		}
		row.startWindowIfExpired(now, SEND_WINDOW);
		if (row.getSentCount() >= MAX_SENDS_PER_WINDOW) {
			return IssueResult.notSent(Duration.between(now, row.getWindowStartedAt().plus(SEND_WINDOW)));
		}
		row.reissue(codeHash, now.plus(CODE_LIFETIME), now);
		eventPublisher.publishEvent(new EmailCodeRequested(email, purpose, code));
		return IssueResult.sentNow();
	}

	/**
	 * 코드를 확인하고 맞으면 소모한다(한 번만 쓸 수 있다. 행은 발송 이력 때문에 남기고 만료시킨다). 틀리면 400
	 * EMAIL_CODE_INVALID이고 틀린 횟수가 저장된다.
	 * 호출하는 쪽의 작업이 이 예외로 롤백돼도 틀린 횟수는 남아야 하므로 별도 트랜잭션에서 커밋한다(REQUIRES_NEW).
	 * 그래서 맞은 코드는 호출하는 쪽이 이후에 실패해도 이미 소모된 상태다(다시 받아야 한다).
	 * 없는 코드·만료·횟수 초과·불일치는 같은 오류로 구분하지 않는다.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = ApiException.class)
	public void verify(String email, EmailCodePurpose purpose, String code) {
		EmailCode row = repository.findForUpdate(email, purpose)
			.orElseThrow(() -> new ApiException(ErrorCode.EMAIL_CODE_INVALID));
		// 만료 판정 시각은 잠금을 얻은 뒤에 읽는다. 잠금을 기다리는 사이에 만료된 코드를 받아들이지 않기 위해서다
		Instant now = Instant.now();
		if (!row.getExpiresAt().isAfter(now) || row.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
			throw new ApiException(ErrorCode.EMAIL_CODE_INVALID);
		}
		if (code == null || !matches(row.getCodeHash(), hash(purpose, email, code))) {
			row.recordFailure();
			throw new ApiException(ErrorCode.EMAIL_CODE_INVALID);
		}
		row.consume(now);
	}

	// 탈퇴할 때 그 이메일의 남은 코드를 모두 무효로 만든다(발송 이력은 남긴다)
	@Transactional
	public void invalidateAll(String email) {
		repository.invalidateAllByEmail(email, Instant.now());
	}

	// 000000~999999, 앞자리 0 포함 6자리
	private static String newCode() {
		return "%06d".formatted(RANDOM.nextInt(1_000_000));
	}

	static String hash(EmailCodePurpose purpose, String email, String code) {
		return TokenHasher.sha256(purpose.name() + ":" + email + ":" + code);
	}

	// 해시 비교는 걸린 시간으로 일치한 자리 수를 알 수 없게 고정 시간으로 한다
	private static boolean matches(String storedHash, String candidateHash) {
		return MessageDigest.isEqual(storedHash.getBytes(StandardCharsets.UTF_8),
			candidateHash.getBytes(StandardCharsets.UTF_8));
	}
}
