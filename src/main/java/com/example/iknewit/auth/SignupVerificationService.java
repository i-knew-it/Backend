package com.example.iknewit.auth;

import com.example.iknewit.auth.emailcode.EmailCodePurpose;
import com.example.iknewit.auth.emailcode.EmailCodeService;
import com.example.iknewit.auth.emailcode.EmailCodeService.IssueResult;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.auth.ratelimit.AuthRateLimiter;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.AccountDeletionPolicy;
import com.example.iknewit.user.Emails;
import com.example.iknewit.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가입 전 이메일 인증.
 * 1. 인증번호 발송: 이미 가입된 이메일은 409 EMAIL_ALREADY_EXISTS, 탈퇴 유예 중인 이메일은 409 ACCOUNT_PENDING_DELETION
 *    (오지 않는 메일을 기다리지 않게 바로 알려준다. 가입 API는 인증 토큰이 없으면 400이라 가입 여부를 알려주지 않으므로,
 *    인증 전에 가입 여부가 드러나는 곳은 이 API뿐이다. 사용자와 합의한 동작이고 IP당 분당 제한으로 대량 조회를 늦춘다)
 * 2. 인증번호 확인: 맞으면 그 이메일로만 가입할 수 있는 인증 토큰(기본 30분)을 준다. 번호는 확인과 함께 소모된다
 * 3. 가입: 토큰이 없거나 만료·위조됐거나 가입 이메일과 다르면 400 EMAIL_VERIFICATION_REQUIRED
 * 구글 가입은 구글이 인증한 이메일(email_verified)만 받으므로 이 과정을 거치지 않는다
 */
@Service
public class SignupVerificationService {

	// 인증 토큰 길이 상한. 실제 토큰은 수백 자이고, 넘는 값은 파싱하지 않고 같은 400으로 거절한다
	static final int MAX_TOKEN_LENGTH = 2048;

	private final UserRepository userRepository;
	private final AccountDeletionPolicy deletionPolicy;
	private final EmailCodeService emailCodeService;
	private final JwtProvider jwtProvider;
	private final AuthRateLimiter rateLimiter;
	private final Duration tokenLifetime;

	public SignupVerificationService(UserRepository userRepository, AccountDeletionPolicy deletionPolicy,
		EmailCodeService emailCodeService, JwtProvider jwtProvider,
		AuthRateLimiter rateLimiter,
		@Value("${auth.email-verification.token-lifetime:PT30M}") Duration tokenLifetime) {
		this.userRepository = userRepository;
		this.deletionPolicy = deletionPolicy;
		this.emailCodeService = emailCodeService;
		this.jwtProvider = jwtProvider;
		this.rateLimiter = rateLimiter;
		this.tokenLifetime = tokenLifetime;
	}

	/** 가입 인증번호 발송. 재발송 60초·시간당 5회를 넘으면 429 + Retry-After */
	@Transactional
	public void sendCode(String rawEmail, String clientIp) {
		rateLimiter.checkIp(clientIp);
		String email = Emails.normalize(rawEmail);
		requireNotRegistered(email);
		IssueResult result = emailCodeService.issue(email, EmailCodePurpose.SIGNUP);
		if (!result.sent()) {
			throw new ApiException(ErrorCode.TOO_MANY_REQUESTS, "인증번호를 너무 자주 요청했습니다. 잠시 후 다시 시도해주세요.",
				result.retryAfterSeconds());
		}
	}

	/**
	 * 인증번호 확인. 맞으면 가입용 인증 토큰을 돌려준다. 틀리면 400 EMAIL_CODE_INVALID(5번째 오답부터 그 번호는 무효).
	 * 확인은 오답 횟수를 남기려고 별도 트랜잭션(REQUIRES_NEW)에서 하므로 여기는 트랜잭션을 열지 않는다
	 */
	public VerifiedEmail verify(String rawEmail, String code, String clientIp) {
		rateLimiter.checkIp(clientIp);
		String email = Emails.normalize(rawEmail);
		emailCodeService.verify(email, EmailCodePurpose.SIGNUP, code);
		return new VerifiedEmail(jwtProvider.createEmailVerificationToken(email, tokenLifetime),
			tokenLifetime.toSeconds());
	}

	/** 가입 요청의 인증 토큰이 이 이메일(정규화된 값)을 인증한 것인지 확인한다 */
	public void requireVerified(String verificationToken, String email) {
		if (verificationToken == null || verificationToken.isBlank()
			|| verificationToken.length() > MAX_TOKEN_LENGTH) {
			throw new ApiException(ErrorCode.EMAIL_VERIFICATION_REQUIRED);
		}
		String verifiedEmail;
		try {
			verifiedEmail = jwtProvider.parseVerifiedEmail(verificationToken.strip());
		} catch (ApiException e) {
			// 만료(TOKEN_EXPIRED)·위조(TOKEN_INVALID)를 401로 내리면 프론트가 로그인 만료로 오해하므로 400으로 바꾼다
			throw new ApiException(ErrorCode.EMAIL_VERIFICATION_REQUIRED);
		}
		if (!email.equals(verifiedEmail)) {
			throw new ApiException(ErrorCode.EMAIL_VERIFICATION_REQUIRED);
		}
	}

	private void requireNotRegistered(String email) {
		if (userRepository.existsByEmailAndDeletedAtIsNull(email)) {
			throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
		}
		userRepository.findFirstByEmailAndDeletedAtAfterOrderByDeletedAtDesc(email, deletionPolicy.cutoff(Instant.now()))
			.ifPresent(pending -> {
				throw deletionPolicy.pendingDeletion(pending);
			});
	}

	public record VerifiedEmail(String token, long expiresInSeconds) {
	}
}
