package com.example.iknewit.notification;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.notification.dto.FcmTokenRequest;
import com.example.iknewit.notification.dto.NotificationSettingsRequest;
import com.example.iknewit.notification.dto.NotificationSettingsResponse;
import com.example.iknewit.user.UserRepository;
import com.github.f4b6a3.ulid.UlidCreator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FCM 토큰 등록과 알림 설정 조회·변경.
 */
@Service
public class NotificationService {

	// 사용자당 보관하는 토큰(기기) 수. 넘으면 가장 오래전에 등록·갱신된 것부터 지운다
	static final int MAX_TOKENS_PER_USER = 5;

	// 토큰 등록의 최대 시도 횟수(교착으로 중단되었을 때만 다시 시도)
	static final int MAX_REGISTER_ATTEMPTS = 3;

	private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

	private final UserRepository userRepository;
	private final UserFcmTokenRepository tokenRepository;
	private final UserNotificationSettingRepository settingRepository;
	private final TransactionTemplate transactionTemplate;

	public NotificationService(UserRepository userRepository, UserFcmTokenRepository tokenRepository,
		UserNotificationSettingRepository settingRepository, PlatformTransactionManager transactionManager) {
		this.userRepository = userRepository;
		this.tokenRepository = tokenRepository;
		this.settingRepository = settingRepository;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
	}

	/**
	 * 토큰을 등록한다(같은 토큰을 다시 보내면 갱신). 사용자 행을 잠가서 같은 사용자의 동시 등록이 5개 제한을 넘기지 못하게
	 * 한다. 다른 사용자가 쓰던 토큰(같은 기기로 다른 계정에 로그인)이면 지금 사용자 것으로 옮긴다.
	 * 서로 다른 두 사용자가 같은 두 기기 토큰을 맞바꿔 동시에 등록하면(둘 다 5개 한도) 서로의 토큰 행을 기다리는 교착이
	 * 생길 수 있고 PostgreSQL이 한쪽을 중단시킨다. 중단된 트랜잭션 안에서는 이어서 할 수 없으므로 교착일 때만 등록 전체를
	 * 새 트랜잭션으로 다시 시도한다(최대 {@value #MAX_REGISTER_ATTEMPTS}번, 그 밖의 오류는 다시 시도하지 않는다).
	 */
	public void registerToken(String userId, FcmTokenRequest request) {
		String token = request.token().strip();
		String deviceInfo = request.deviceInfo() == null || request.deviceInfo().isBlank()
			? null : request.deviceInfo().strip();
		// PostgreSQL text/varchar는 NUL(U+0000)을 저장하지 못해 500이 되므로 미리 400으로 거절한다
		if (token.indexOf('\u0000') >= 0 || (deviceInfo != null && deviceInfo.indexOf('\u0000') >= 0)) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "사용할 수 없는 문자가 포함되어 있습니다.");
		}

		for (int attempt = 1;; attempt++) {
			try {
				transactionTemplate.executeWithoutResult(status -> registerOnce(userId, token, deviceInfo));
				return;
			} catch (PessimisticLockingFailureException e) {
				if (attempt >= MAX_REGISTER_ATTEMPTS) {
					throw e;
				}
				log.warn("FCM 토큰 등록 중 교착이 발생해 다시 시도합니다: attempt={}", attempt);
			}
		}
	}

	private void registerOnce(String userId, String token, String deviceInfo) {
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

	/**
	 * 로그아웃하는 기기의 토큰을 지운다. 사용자와 토큰을 함께 조건으로 걸어서 본인 토큰만 지우고, 없거나 다른 계정의
	 * 토큰이면 아무것도 지우지 않은 채 정상 종료한다(존재 여부를 응답으로 구별하지 못하게 한다). 한 번의 DELETE라 사용자 행을
	 * 잠그지 않는다: 등록과 달리 개수 제한 경합이 없고, 같은 토큰을 동시에 지워도 결과가 같다. 탈퇴한 계정의 토큰도 지울 수 있게
	 * 사용자 존재는 확인하지 않는다.
	 */
	public void deleteToken(String userId, FcmTokenRequest request) {
		String token = request.token().strip();
		// 등록과 같은 이유로 NUL(U+0000)은 PostgreSQL이 다루지 못해 500이 되므로 미리 400으로 거절한다
		if (token.indexOf('\u0000') >= 0) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "사용할 수 없는 문자가 포함되어 있습니다.");
		}
		tokenRepository.deleteByUserIdAndTokens(userId, List.of(token));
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
