package com.example.iknewit.onboarding;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.notification.UserNotificationSetting;
import com.example.iknewit.notification.UserNotificationSettingRepository;
import com.example.iknewit.onboarding.dto.FieldLevelRequest;
import com.example.iknewit.onboarding.dto.OnboardingRequest;
import com.example.iknewit.onboarding.dto.OnboardingStatusResponse;
import com.example.iknewit.question.ConceptTags;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserLevel;
import com.example.iknewit.user.UserLevelRepository;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserStreak;
import com.example.iknewit.user.UserStreakRepository;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OnboardingService {

	// 알림을 끄더라도 notify_at은 NOT NULL이라 넣어 두는 기본 시각. 나중에 알림을 켤 때 시작값으로 쓴다
	private static final LocalTime DEFAULT_NOTIFY_AT = LocalTime.of(9, 0);

	private final UserRepository userRepository;
	private final UserLevelRepository userLevelRepository;
	private final UserNotificationSettingRepository notificationSettingRepository;
	private final UserStreakRepository userStreakRepository;

	public OnboardingService(UserRepository userRepository, UserLevelRepository userLevelRepository,
		UserNotificationSettingRepository notificationSettingRepository, UserStreakRepository userStreakRepository) {
		this.userRepository = userRepository;
		this.userLevelRepository = userLevelRepository;
		this.notificationSettingRepository = notificationSettingRepository;
		this.userStreakRepository = userStreakRepository;
	}

	@Transactional
	public void completeOnboarding(String userId, OnboardingRequest request) {
		validateFields(request.fields());
		String timezone = validateTimezone(request.timezone());

		// 사용자 행을 잠그고 완료 여부를 확인한다. 더블클릭 등으로 요청이 겹쳐도 한 번만 처리되고 나머지는 409가 된다
		// (잠그지 않으면 둘 다 "미완료"로 보고 진행하다가 UNIQUE 제약 위반 같은 500이 난다)
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		if (user.isOnboardingCompleted()) {
			throw new ApiException(ErrorCode.ONBOARDING_ALREADY_DONE);
		}

		for (FieldLevelRequest field : request.fields()) {
			userLevelRepository.save(UserLevel.builder()
				.userId(userId)
				.conceptTag(field.conceptTag())
				.level(field.level())
				.build());
		}
		boolean notify = request.notifyAt() != null;
		notificationSettingRepository.save(UserNotificationSetting.builder()
			.userId(userId)
			.notifyAt(notify ? request.notifyAt() : DEFAULT_NOTIFY_AT)
			.enabled(notify)
			.build());
		userStreakRepository.save(UserStreak.builder().userId(userId).build());
		user.completeOnboarding(timezone);
	}

	@Transactional(readOnly = true)
	public OnboardingStatusResponse getStatus(String userId) {
		User user = userRepository.findByIdAndDeletedAtIsNull(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		return new OnboardingStatusResponse(user.isOnboardingCompleted());
	}

	private void validateFields(List<FieldLevelRequest> fields) {
		Set<String> seen = new HashSet<>();
		for (FieldLevelRequest field : fields) {
			if (!ConceptTags.ALL.contains(field.conceptTag())) {
				throw new ApiException(ErrorCode.VALIDATION_ERROR, "지원하지 않는 분야입니다: " + field.conceptTag());
			}
			if (!seen.add(field.conceptTag())) {
				throw new ApiException(ErrorCode.VALIDATION_ERROR, "같은 분야를 중복해서 선택할 수 없습니다: " + field.conceptTag());
			}
		}
	}

	// 지역 ID(Asia/Seoul)만 허용한다. ZoneId.of는 "+09:00" 같은 오프셋도 받아서 목록으로 확인한다
	private String validateTimezone(String timezone) {
		if (timezone == null) {
			return null;
		}
		if (!ZoneId.getAvailableZoneIds().contains(timezone)) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "올바른 타임존이 아닙니다. 예: Asia/Seoul");
		}
		return timezone;
	}
}
