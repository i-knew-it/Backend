package com.example.iknewit.user;

import com.example.iknewit.auth.PasswordResetTokenRepository;
import com.example.iknewit.auth.RefreshTokenRepository;
import com.example.iknewit.auth.emailcode.EmailCodePurpose;
import com.example.iknewit.auth.emailcode.EmailCodeService;
import com.example.iknewit.auth.emailcode.EmailCodeService.IssueResult;
import com.example.iknewit.auth.ratelimit.AuthRateLimiter;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.group.GroupOwnership;
import com.example.iknewit.notification.UserFcmTokenRepository;
import com.example.iknewit.user.dto.DeleteAccountRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴(명세 F-09 "계정 삭제"). 바로 지우지 않고 deleted_at을 찍어 유예(30일)에 들어간다.
 * - 본인 확인: 비밀번호가 있는 계정은 비밀번호, 없는 계정(소셜 가입)은 메일로 받은 6자리 코드. Access Token만으로는 탈퇴할 수 없다
 * - 탈퇴하면 바로 모든 기기에서 로그아웃(Refresh Token 삭제)되고 알림이 멈춘다(FCM 토큰 삭제). 남은 메일 인증번호는 무효로
 *   만든다(발송 제한 이력은 남긴다). 학습 데이터는 유예 동안 남는다
 * - 유예 중에는 로그인·가입 대신 복구를 안내하고(409 ACCOUNT_PENDING_DELETION), 유예가 끝나면 AccountPurgeScheduler가 지운다
 * 다른 API는 deleted_at이 있는 계정을 이미 401 TOKEN_INVALID로 거절하므로 남은 Access Token(최대 30분)으로도 쓸 수 없다.
 */
@Service
public class AccountDeletionService {

	private final UserRepository userRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final PasswordResetTokenRepository passwordResetTokenRepository;
	private final UserFcmTokenRepository fcmTokenRepository;
	private final EmailCodeService emailCodeService;
	private final PasswordEncoder passwordEncoder;
	private final AuthRateLimiter rateLimiter;
	private final GroupOwnership groupOwnership;

	public AccountDeletionService(UserRepository userRepository, RefreshTokenRepository refreshTokenRepository,
		PasswordResetTokenRepository passwordResetTokenRepository, UserFcmTokenRepository fcmTokenRepository,
		EmailCodeService emailCodeService, PasswordEncoder passwordEncoder, AuthRateLimiter rateLimiter,
		GroupOwnership groupOwnership) {
		this.userRepository = userRepository;
		this.refreshTokenRepository = refreshTokenRepository;
		this.passwordResetTokenRepository = passwordResetTokenRepository;
		this.fcmTokenRepository = fcmTokenRepository;
		this.emailCodeService = emailCodeService;
		this.passwordEncoder = passwordEncoder;
		this.rateLimiter = rateLimiter;
		this.groupOwnership = groupOwnership;
	}

	/**
	 * 비밀번호가 없는 계정(소셜 가입)에 탈퇴 확인 코드를 보낸다. 비밀번호가 있는 계정은 비밀번호로 확인하므로 400이다.
	 * 재발송 간격(60초)·시간당 횟수(5회)에 걸리면 429와 Retry-After를 준다(로그인한 본인이라 숨길 것이 없다).
	 */
	// 읽기 전용으로 두면 안 된다: 안에서 부르는 issue()가 이 트랜잭션에 참여해 코드 행을 쓴다
	@Transactional
	public void sendDeletionCode(String userId) {
		// 사용자 행을 잠근다. 소셜 로그인이 이메일을 바꾸는 중이면 끝난 뒤의 새 이메일로 보낸다(옛 이메일에 유효한 번호가 남지 않게)
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		if (hasPassword(user)) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "비밀번호로 본인을 확인하는 계정입니다.");
		}
		IssueResult result = emailCodeService.issue(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE);
		if (!result.sent()) {
			throw new ApiException(ErrorCode.TOO_MANY_REQUESTS, "인증번호를 너무 자주 요청했습니다. 잠시 후 다시 시도해주세요.",
				result.retryAfterSeconds());
		}
	}

	/**
	 * 본인을 확인한 뒤 탈퇴 유예에 넣는다. 사용자 행을 잠가 같은 사용자의 탈퇴·로그인·토큰 갱신과 겹치지 않게 한다
	 * (다른 인증 작업과 같은 "사용자 행 → 토큰 행" 순서).
	 * 비밀번호 오답은 로그인과 같은 실패 횟수 제한(이메일+IP 5회 → 15분 차단)을 받는다. Access Token이 새어도 비밀번호를
	 * 무작위로 맞혀 탈퇴시킬 수 없게 하기 위해서다. 오답이 401이 아닌 400인 이유는 프론트가 401을 토큰 만료로 보고
	 * 로그아웃 처리하지 않게 하려는 것이다.
	 */
	@Transactional
	public void deleteAccount(String userId, DeleteAccountRequest request, String clientIp) {
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		if (hasPassword(user)) {
			confirmPassword(user, request.password(), clientIp);
		} else {
			if (request.code() == null) {
				throw new ApiException(ErrorCode.VALIDATION_ERROR, "메일로 받은 인증번호를 입력해주세요.");
			}
			emailCodeService.verify(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE, request.code());
		}

		user.softDelete();
		refreshTokenRepository.deleteAllByUserId(userId);
		passwordResetTokenRepository.deleteAllByUserId(userId);
		fcmTokenRepository.deleteAllByUserId(userId);
		emailCodeService.invalidateAll(user.getEmail());
		// 내가 방장인 그룹은 활동 중인 멤버에게 바로 넘긴다(유예 30일 동안 그룹 관리가 멈추지 않게). 멤버 자격은 남는다
		groupOwnership.onAccountWithdrawn(userId);
	}

	private void confirmPassword(User user, String password, String clientIp) {
		if (password == null || password.isEmpty()) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "비밀번호를 입력해주세요.");
		}
		rateLimiter.checkLogin(clientIp, user.getEmail());
		if (!passwordEncoder.matches(password, user.getPasswordHash())) {
			rateLimiter.recordFailure(clientIp, user.getEmail());
			throw new ApiException(ErrorCode.INVALID_PASSWORD);
		}
		rateLimiter.recordSuccess(clientIp, user.getEmail());
	}

	private static boolean hasPassword(User user) {
		return user.getPasswordHash() != null;
	}
}
