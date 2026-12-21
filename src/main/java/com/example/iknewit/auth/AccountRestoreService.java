package com.example.iknewit.auth;

import com.example.iknewit.auth.dto.RestoreAccountRequest;
import com.example.iknewit.auth.dto.RestoreCodeRequest;
import com.example.iknewit.auth.emailcode.EmailCodePurpose;
import com.example.iknewit.auth.emailcode.EmailCodeService;
import com.example.iknewit.auth.ratelimit.AuthRateLimiter;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.AccountDeletionPolicy;
import com.example.iknewit.user.Emails;
import com.example.iknewit.user.Nickname;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserRepository.PendingAccount;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴 유예(30일) 중인 계정의 복구. 로그인 화면에서 409 ACCOUNT_PENDING_DELETION을 받은 사용자가 쓴다.
 * - 비밀번호로 가입한 계정: 이메일 + 비밀번호
 * - 구글 계정: 이메일로 받은 6자리 인증번호(코드 요청은 가입 여부를 숨기려고 항상 같은 응답)
 * 복구하면 deleted_at을 비우고 바로 로그인시킨다(로그인과 같은 응답). 실패 응답은 로그인과 같이 INVALID_CREDENTIALS라서
 * 유예 중인 계정이 있는지 드러나지 않는다(코드 오답은 EMAIL_CODE_INVALID).
 */
@Service
public class AccountRestoreService {

	private static final int NICKNAME_ATTEMPTS = 10;

	private final UserRepository userRepository;
	private final AuthService authService;
	private final EmailCodeService emailCodeService;
	private final PasswordEncoder passwordEncoder;
	private final AuthRateLimiter rateLimiter;
	private final AccountDeletionPolicy deletionPolicy;
	// 유예 중인 계정이 없을 때도 같은 시간이 걸리도록 비교에 쓰는 더미 해시
	private final String dummyPasswordHash;

	public AccountRestoreService(UserRepository userRepository, AuthService authService,
		EmailCodeService emailCodeService, PasswordEncoder passwordEncoder, AuthRateLimiter rateLimiter,
		AccountDeletionPolicy deletionPolicy) {
		this.userRepository = userRepository;
		this.authService = authService;
		this.emailCodeService = emailCodeService;
		this.passwordEncoder = passwordEncoder;
		this.rateLimiter = rateLimiter;
		this.deletionPolicy = deletionPolicy;
		this.dummyPasswordHash = passwordEncoder.encode("dummy-password-for-timing");
	}

	/**
	 * 구글 계정 복구용 인증번호를 보낸다. 유예 중인 비밀번호 없는 계정이 있을 때만 실제로 보내고, 그 밖의 경우(없는 이메일,
	 * 비밀번호 계정, 재발송 간격·횟수 초과)도 호출자에게는 같은 결과다(가입·탈퇴 여부를 알려주지 않기 위해).
	 * 메일 폭탄은 IP당 분당 제한과 이메일별 발송 제한(60초 간격, 시간당 5회)이 막는다.
	 */
	@Transactional
	public void sendRestoreCode(RestoreCodeRequest request, String clientIp) {
		rateLimiter.checkIp(clientIp);
		String email = Emails.normalize(request.email());
		findPending(email, Instant.now())
			.filter(account -> account.getPasswordHash() == null)
			.ifPresent(user -> emailCodeService.issue(email, EmailCodePurpose.ACCOUNT_RESTORE));
	}

	/**
	 * 본인을 확인하고 복구한 뒤 로그인시킨다. 로그인과 같은 시도 제한(IP 분당, 이메일+IP 5회 실패 차단)을 받는다.
	 * 유예 중에 다른 사람이 같은 닉네임을 가져갔으면 뒤에 숫자를 붙여 겹치지 않게 바꾼다(소셜 가입과 같은 방식).
	 *
	 * 확인과 잠금의 순서(로그인과 같은 원칙): 잠그지 않고 먼저 확인해서 틀린 요청은 잠금을 잡지 않게 하고, 맞은 요청만
	 * 사용자 행을 잠근 뒤 최신 행으로 다시 확인한다. 잠그기 전에는 엔티티가 아니라 값만 읽어서(PendingAccount) 잠금 조회가
	 * 항상 DB의 최신 행을 돌려준다. 잠근 뒤에는
	 * - 아직 유예 중이면: 처음 확인한 것과 같은 탈퇴(삭제 시각이 같음)인지 본다. 그사이 복구됐다가 다시 탈퇴했다면 새 탈퇴를
	 *   옛 확인으로 취소하지 않는다. 유예 중인 계정은 비밀번호를 바꿀 수 없으므로(재설정은 활성 계정만) 같은 탈퇴면 해시도 같다
	 * - 이미 복구됐으면(동시 요청이 먼저 복구): 비밀번호 복구는 최신 해시로 다시 확인한 뒤 로그인시킨다(멱등). 그사이
	 *   비밀번호가 바뀌었으면 옛 비밀번호로 세션을 만들지 않는다. 인증번호 복구는 먼저 끝난 요청이 번호를 소모하므로
	 *   두 번째 요청은 인증번호 확인에서 이미 실패한다(멱등이 아니다)
	 */
	@Transactional
	public AuthResult restore(RestoreAccountRequest request, String clientIp) {
		rateLimiter.checkIp(clientIp);
		String email = Emails.normalize(request.email());
		rateLimiter.checkLogin(clientIp, email);
		Instant now = Instant.now();
		Instant cutoff = deletionPolicy.cutoff(now);
		PendingAccount pending = userRepository.findPendingAccounts(email, cutoff, PageRequest.of(0, 1))
			.stream().findFirst().orElse(null);

		boolean byPassword;
		if (request.password() != null) {
			byPassword = true;
			// 계정이 없거나 비밀번호 없는 계정이어도 더미 해시와 한 번 비교해 응답 시간을 맞춘다
			String hash = pending != null ? pending.getPasswordHash() : null;
			boolean matches = passwordEncoder.matches(request.password(), hash != null ? hash : dummyPasswordHash);
			if (hash == null || !matches) {
				throw failRestore(clientIp, email);
			}
		} else if (request.code() != null) {
			byPassword = false;
			// 코드는 유예 중인 비밀번호 없는 계정에만 보내므로, 그 밖의 경우에는 확인할 코드가 없어 여기서 실패한다
			emailCodeService.verify(email, EmailCodePurpose.ACCOUNT_RESTORE, request.code());
			if (pending == null || pending.getPasswordHash() != null) {
				throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
			}
		} else {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "비밀번호 또는 메일로 받은 인증번호를 입력해주세요.");
		}

		User user = userRepository.findAnyByIdForUpdate(pending.getId())
			.orElseThrow(() -> new ApiException(ErrorCode.INVALID_CREDENTIALS));
		if (!user.isDeleted()) {
			// 동시에 온 다른 복구 요청이 먼저 복구했다. 비밀번호 복구만 최신 해시로 다시 확인하고 로그인시킨다
			if (!byPassword || user.getPasswordHash() == null
				|| !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
				throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
			}
			rateLimiter.recordSuccess(clientIp, email);
			return authService.startSession(user);
		}
		// 처음 확인한 탈퇴와 다른 탈퇴(그사이 복구 후 다시 탈퇴)이거나 그사이 유예가 끝났으면 복구하지 않는다.
		// 유예 만료는 요청 시작 때의 cutoff가 아니라 잠금을 얻은 지금 시각으로 다시 판단한다
		// (마감 직전에 요청하고 비밀번호 비교·잠금 대기 사이에 마감이 지나면 거절해야 한다)
		if (!user.getDeletedAt().equals(pending.getDeletedAt())
			|| !user.getDeletedAt().isAfter(deletionPolicy.cutoff(Instant.now()))) {
			throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
		}
		// 유예 중에는 같은 이메일로 가입할 수 없지만, 기능 이전에 생긴 계정 등 예외에 대비해 활성 계정과 겹치면 거절한다
		if (userRepository.existsByEmailAndDeletedAtIsNull(email)) {
			throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
		}
		if (userRepository.existsActiveByNickname(user.getNickname())) {
			user.changeNickname(freeNickname(user.getNickname()));
		}
		user.restore();
		try {
			userRepository.saveAndFlush(user);
		} catch (DataIntegrityViolationException e) {
			// 확인과 저장 사이에 같은 이메일·닉네임이 생긴 경우. 어느 유니크 인덱스인지로 구분한다(가입과 같은 방식).
			// 닉네임이면 다시 시도할 때 새 닉네임이 정해진다
			throw new ApiException(AuthService.violatesNicknameIndex(e)
				? ErrorCode.NICKNAME_ALREADY_EXISTS : ErrorCode.EMAIL_ALREADY_EXISTS);
		}
		rateLimiter.recordSuccess(clientIp, email);
		return authService.startSession(user);
	}

	private Optional<PendingAccount> findPending(String email, Instant now) {
		return userRepository.findPendingAccounts(email, deletionPolicy.cutoff(now), PageRequest.of(0, 1)).stream()
			.findFirst();
	}

	private ApiException failRestore(String clientIp, String email) {
		rateLimiter.recordFailure(clientIp, email);
		return new ApiException(ErrorCode.INVALID_CREDENTIALS);
	}

	private String freeNickname(String base) {
		for (int attempt = 0; attempt < NICKNAME_ATTEMPTS; attempt++) {
			String candidate = Nickname.withRandomSuffix(base);
			if (!userRepository.existsActiveByNickname(candidate)) {
				return candidate;
			}
		}
		throw new ApiException(ErrorCode.NICKNAME_ALREADY_EXISTS);
	}
}
