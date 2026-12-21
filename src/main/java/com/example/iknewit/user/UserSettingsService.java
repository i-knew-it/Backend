package com.example.iknewit.user;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.onboarding.FieldSelection;
import com.example.iknewit.onboarding.dto.FieldLevelRequest;
import com.example.iknewit.user.dto.FieldLevelResponse;
import com.example.iknewit.user.dto.UserSettingsRequest;
import com.example.iknewit.user.dto.UserSettingsResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 내 학습 설정(분야·수준) 조회와 변경. 온보딩 때 고른 값을 나중에 바꾸는 용도다(명세 F-09).
 * 바뀐 설정은 아직 배정되지 않은 날의 질문부터 적용된다. 오늘의 질문이 이미 배정됐으면 그 질문은 그대로다
 * (하루 고정, daily_question_assignments).
 */
@Service
public class UserSettingsService {

	private final UserRepository userRepository;
	private final UserLevelRepository userLevelRepository;

	public UserSettingsService(UserRepository userRepository, UserLevelRepository userLevelRepository) {
		this.userRepository = userRepository;
		this.userLevelRepository = userLevelRepository;
	}

	@Transactional(readOnly = true)
	public UserSettingsResponse getSettings(String userId) {
		User user = userRepository.findByIdAndDeletedAtIsNull(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		requireOnboarded(user);
		return toResponse(userLevelRepository.findByUserIdOrderByIdAsc(userId));
	}

	/**
	 * 보낸 항목만 바꾼다. 사용자 행을 잠가서 같은 사용자의 설정 변경끼리(더블클릭, 여러 탭) 겹치지 않게 한다.
	 * 분야 목록은 지웠다가 다시 넣지 않고 차이만 반영한다: 같은 트랜잭션에서 같은 분야를 지우고 넣으면 Hibernate가
	 * INSERT를 DELETE보다 먼저 내보내 UNIQUE(user_id, concept_tag)에 걸린다.
	 */
	@Transactional
	public UserSettingsResponse updateSettings(String userId, UserSettingsRequest request) {
		if (request.fields() != null) {
			FieldSelection.validate(request.fields());
		}
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		requireOnboarded(user);

		if (request.fields() != null) {
			replaceFields(userId, request.fields());
		}
		return toResponse(userLevelRepository.findByUserIdOrderByIdAsc(userId));
	}

	private void replaceFields(String userId, List<FieldLevelRequest> fields) {
		Map<String, FieldLevelRequest> wanted = new LinkedHashMap<>();
		for (FieldLevelRequest field : fields) {
			wanted.put(field.conceptTag(), field);
		}
		for (UserLevel current : userLevelRepository.findByUserId(userId)) {
			FieldLevelRequest keep = wanted.remove(current.getConceptTag());
			if (keep == null) {
				userLevelRepository.delete(current);
			} else if (keep.level() != current.getLevel()) {
				current.changeLevel(keep.level());
			}
		}
		// 남은 것은 새로 고른 분야다. 요청 순서대로 넣어 id(ULID) 순서가 고른 순서가 되게 한다
		for (FieldLevelRequest added : wanted.values()) {
			userLevelRepository.save(UserLevel.builder()
				.userId(userId).conceptTag(added.conceptTag()).level(added.level()).build());
		}
		// 응답을 만들기 전에 변경을 반영해서 조회 결과에 보이게 한다
		userLevelRepository.flush();
	}

	// 온보딩 전에는 바꿀 설정이 없다(분야가 비어 있다). 알림 설정 API와 같은 403으로 온보딩 화면으로 보낸다
	private void requireOnboarded(User user) {
		if (!user.isOnboardingCompleted()) {
			throw new ApiException(ErrorCode.ONBOARDING_REQUIRED);
		}
	}

	private UserSettingsResponse toResponse(List<UserLevel> levels) {
		return new UserSettingsResponse(levels.stream().map(FieldLevelResponse::from).toList());
	}
}
