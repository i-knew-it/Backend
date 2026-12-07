package com.example.iknewit.notification;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.notification.dto.FcmTokenRequest;
import com.example.iknewit.notification.dto.NotificationSettingsRequest;
import com.example.iknewit.notification.dto.NotificationSettingsResponse;
import com.example.iknewit.user.UserRepository;
import com.github.f4b6a3.ulid.UlidCreator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FCM 토큰 등록과 알림 설정 조회·변경.
 */
@Service
public class NotificationService {

	// 사용자당 보관하는 토큰(기기) 수. 넘으면 가장 오래전에 등록·갱신된 것부터 지운다
	static final int MAX_TOKENS_PER_USER = 5;

	private final UserRepository userRepository;
	private final UserFcmTokenRepository tokenRepository;
	private final UserNotificationSettingRepository settingRepository;

	public NotificationService(UserRepository userRepository, UserFcmTokenRepository tokenRepository,
		UserNotificationSettingRepository settingRepository) {
		this.userRepository = userRepository;
		this.tokenRepository = tokenRepository;
		this.settingRepository = settingRepository;
	}

	/**
	 * 토큰을 등록한다(같은 토큰을 다시 보내면 갱신). 사용자 행을 잠가서 같은 사용자의 동시 등록이 5개 제한을 넘기지 못하게
	 * 한다. 다른 사용자가 쓰던 토큰(같은 기기로 다른 계정에 로그인)이면 지금 사용자 것으로 옮긴다.
	 */
	@Transactional
	public void registerToken(String userId, FcmTokenRequest request) {
		String token = request.token().strip();
		String deviceInfo = request.deviceInfo() == null || request.deviceInfo().isBlank()
			? null : request.deviceInfo().strip();
		// PostgreSQL text/varchar는 NUL(U+0000)을 저장하지 못해 500이 되므로 미리 400으로 거절한다
		if (token.indexOf('\u0000') >= 0 || (deviceInfo != null && deviceInfo.indexOf('\u0000') >= 0)) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "사용할 수 없는 문자가 포함되어 있습니다.");
		}

		// Access Token은 DB를 확인하지 않으므로 그 사이 탈퇴한 계정이면 인증이 유효하지 않은 것으로 본다
		userRepository.findByIdForUpdate(userId).orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));

		tokenRepository.upsert(UlidCreator.getMonotonicUlid().toString(), userId, token, deviceInfo);

		List<UserFcmToken> tokens = tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(userId);
		int excess = tokens.size() - MAX_TOKENS_PER_USER;
		if (excess > 0) {
			tokenRepository.deleteByUserIdAndTokens(userId,
				tokens.subList(0, excess).stream().map(UserFcmToken::getToken).toList());
		}
	}

	@Transactional(readOnly = true)
	public NotificationSettingsResponse getSettings(String userId) {
		return NotificationSettingsResponse.of(requireSetting(userId));
	}

	@Transactional
	public NotificationSettingsResponse updateSettings(String userId, NotificationSettingsRequest request) {
		UserNotificationSetting setting = requireSetting(userId);
		setting.change(request.enabled(), request.notifyAt());
		return NotificationSettingsResponse.of(setting);
	}

	private UserNotificationSetting requireSetting(String userId) {
		userRepository.findByIdAndDeletedAtIsNull(userId).orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		// 알림 설정은 온보딩에서 만들어진다
		return settingRepository.findByUserId(userId).orElseThrow(() -> new ApiException(ErrorCode.ONBOARDING_REQUIRED));
	}
}
