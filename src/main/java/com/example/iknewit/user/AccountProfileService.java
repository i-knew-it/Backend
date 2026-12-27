package com.example.iknewit.user;

import com.example.iknewit.auth.AuthResult;
import com.example.iknewit.auth.AuthService;
import com.example.iknewit.auth.PasswordPolicy;
import com.example.iknewit.auth.PasswordResetTokenRepository;
import com.example.iknewit.auth.ratelimit.AuthRateLimiter;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.dto.PasswordChangeRequest;
import com.example.iknewit.user.dto.ProfileUpdateRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 마이페이지의 계정 수정(닉네임·비밀번호). 둘 다 사용자 행을 잠그고 처리해 같은 사용자의 로그인·토큰 갱신·탈퇴와
 * 겹치지 않게 한다(CLAUDE.md 개발 주의사항 7·8, "사용자 행 → 토큰 행" 순서).
 */
@Service
public class AccountProfileService {

	private final UserRepository userRepository;
	private final PasswordResetTokenRepository passwordResetTokenRepository;
	private final PasswordEncoder passwordEncoder;
	private final AuthRateLimiter rateLimiter;
	private final AuthService authService;

	public AccountProfileService(UserRepository userRepository,
		PasswordResetTokenRepository passwordResetTokenRepository, PasswordEncoder passwordEncoder,
		AuthRateLimiter rateLimiter, AuthService authService) {
		this.userRepository = userRepository;
		this.passwordResetTokenRepository = passwordResetTokenRepository;
		this.passwordEncoder = passwordEncoder;
		this.rateLimiter = rateLimiter;
		this.authService = authService;
	}

	/**
	 * 닉네임을 바꾼다. 활성 계정 안에서 대소문자 구분 없이 유일해야 하고(나 자신은 빼고 비교해서 Kim → kim처럼
	 * 대소문자만 바꾸는 건 허용), 지금과 똑같으면 아무것도 하지 않는다. 확인과 저장 사이에 다른 사람이 먼저 가져가면
	 * DB 유니크 인덱스(uq_users_nickname_active)가 막고 같은 409로 돌려준다.
	 */
	@Transactional
	public void updateProfile(String userId, ProfileUpdateRequest request) {
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		String nickname = request.nickname();
		if (nickname.equals(user.getNickname())) {
			return;
		}
		if (userRepository.existsActiveByNicknameExcept(nickname, userId)) {
			throw new ApiException(ErrorCode.NICKNAME_ALREADY_EXISTS);
		}
		user.changeNickname(nickname);
		try {
			userRepository.saveAndFlush(user);
		} catch (DataIntegrityViolationException e) {
			if (AuthService.violatesNicknameIndex(e)) {
				throw new ApiException(ErrorCode.NICKNAME_ALREADY_EXISTS);
			}
			throw e;
		}
	}

	/**
	 * 현재 비밀번호를 확인한 뒤 새 비밀번호로 바꾼다. 비밀번호가 없는 계정(소셜 가입)은 400이다.
	 * 현재 비밀번호 오답은 401이 아니라 400 INVALID_PASSWORD이고(프론트가 토큰 만료로 오해해 로그아웃시키지 않게),
	 * 로그인과 같은 실패 횟수 제한(이메일+IP 5회 → 15분 차단)을 받는다. Access Token이 새어도 현재 비밀번호를 무작위로
	 * 맞혀 계정을 빼앗을 수 없게 하기 위해서다.
	 * 바꾸면 비밀번호 재설정 링크와 모든 기기의 Refresh Token을 지우고(다른 기기는 로그아웃), 요청한 기기에는 새 토큰을
	 * 발급해 로그인 상태를 유지한다.
	 */
	@Transactional
	public AuthResult changePassword(String userId, PasswordChangeRequest request, String clientIp) {
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		if (user.getPasswordHash() == null) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "소셜 로그인으로 가입한 계정은 비밀번호가 없어 변경할 수 없습니다.");
		}
		PasswordPolicy.requireConfirmed(request.newPassword(), request.newPasswordConfirm());
		PasswordPolicy.requireWithinBcryptLimit(request.newPassword());

		rateLimiter.checkLogin(clientIp, user.getEmail());
		if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
			rateLimiter.recordFailure(clientIp, user.getEmail());
			throw new ApiException(ErrorCode.INVALID_PASSWORD);
		}
		rateLimiter.recordSuccess(clientIp, user.getEmail());
		if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "새 비밀번호가 지금 비밀번호와 같습니다.");
		}

		user.changePasswordHash(passwordEncoder.encode(request.newPassword()));
		passwordResetTokenRepository.deleteAllByUserId(userId);
		// 기존 Refresh Token을 모두 지우고 이 기기에 새로 발급한다(다른 기기는 갱신 때 로그아웃)
		return authService.startSession(user);
	}
}
