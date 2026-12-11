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
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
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
			.filter(user -> user.getPasswordHash() == null)
			.ifPresent(user -> emailCodeService.issue(email, EmailCodePurpose.ACCOUNT_RESTORE));
	}

	/**
	 * 본인을 확인하고 복구한 뒤 로그인시킨다. 로그인과 같은 시도 제한(IP 분당, 이메일+IP 5회 실패 차단)을 받는다.
	 * 유예 중에 다른 사람이 같은 닉네임을 가져갔으면 뒤에 숫자를 붙여 겹치지 않게 바꾼다(소셜 가입과 같은 방식).
	 */
	@Transactional
	public AuthResult restore(RestoreAccountRequest request, String clientIp) {
		rateLimiter.checkIp(clientIp);
		String email = Emails.normalize(request.email());
		rateLimiter.checkLogin(clientIp, email);
		Instant now = Instant.now();
		User pending = findPending(email, now).orElse(null);

		if (request.password() != null) {
			// 계정이 없거나 비밀번호 없는 계정이어도 더미 해시와 한 번 비교해 응답 시간을 맞춘다
			String hash = pending != null ? pending.getPasswordHash() : null;
			boolean matches = passwordEncoder.matches(request.password(), hash != null ? hash : dummyPasswordHash);
			if (hash == null || !matches) {
				rateLimiter.recordFailure(clientIp, email);
				throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
			}
		} else if (request.code() != null) {
			// 코드는 유예 중인 비밀번호 없는 계정에만 보내므로, 그 밖의 경우에는 확인할 코드가 없어 여기서 실패한다
			emailCodeService.verify(email, EmailCodePurpose.ACCOUNT_RESTORE, request.code());
			if (pending == null || pending.getPasswordHash() != null) {
				throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
			}
		} else {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "비밀번호 또는 메일로 받은 인증번호를 입력해주세요.");
		}

		Optional<User> locked = userRepository.findPendingDeletionForUpdate(pending.getId(), deletionPolicy.cutoff(now));
		if (locked.isEmpty()) {
			// 같은 복구 요청이 동시에 와서(더블클릭) 먼저 복구됐으면 그 계정으로 로그인시킨다(멱등).
			// 그사이 유예가 끝나 완전 삭제 대상이 됐으면 복구할 수 없다
			User restored = userRepository.findByIdForUpdate(pending.getId())
				.orElseThrow(() -> new ApiException(ErrorCode.INVALID_CREDENTIALS));
			rateLimiter.recordSuccess(clientIp, email);
			return authService.startSession(restored);
		}
		User user = locked.get();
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
			// 확인과 저장 사이에 같은 이메일·닉네임이 생긴 경우. 다시 시도하면 닉네임은 새로 정해진다
			throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
		}
		rateLimiter.recordSuccess(clientIp, email);
		return authService.startSession(user);
	}

	private Optional<User> findPending(String email, Instant now) {
		return userRepository.findFirstByEmailAndDeletedAtAfterOrderByDeletedAtDesc(email, deletionPolicy.cutoff(now));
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
