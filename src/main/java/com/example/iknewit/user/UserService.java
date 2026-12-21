package com.example.iknewit.user;

import com.example.iknewit.storage.ObjectStorage;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.dto.StreakResponse;
import com.example.iknewit.user.dto.UserResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

	private final UserRepository userRepository;
	private final UserStreakRepository userStreakRepository;
	private final ObjectStorage storage;
	private final Duration readUrlTtl;

	public UserService(UserRepository userRepository, UserStreakRepository userStreakRepository, ObjectStorage storage,
		@Value("${storage.read-url-ttl:PT1H}") Duration readUrlTtl) {
		this.userRepository = userRepository;
		this.userStreakRepository = userStreakRepository;
		this.storage = storage;
		this.readUrlTtl = readUrlTtl;
	}

	@Transactional(readOnly = true)
	public UserResponse getMe(String userId) {
		// Access Token은 DB를 확인하지 않으므로, 토큰이 유효해도 그 사이 탈퇴(soft delete)한 계정일 수 있다.
		// 이 경우 인증이 유효하지 않은 것으로 보고 401을 준다
		User user = userRepository.findByIdAndDeletedAtIsNull(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		// "오늘"은 서버(UTC) 날짜가 아니라 사용자의 타임존 기준 날짜다. 온보딩 전이라 스트릭 행이 없으면 0으로 본다
		LocalDate today = LocalDate.now(ZoneId.of(user.getTimezone()));
		StreakResponse streak = userStreakRepository.findByUserId(userId)
			.map(found -> StreakResponse.of(found, today))
			.orElse(StreakResponse.empty());
		return UserResponse.from(user, streak, profileImageUrl(user));
	}

	// 이미지가 없거나 저장소가 꺼져 있으면 null. 주소는 서명만 하므로 저장소에 요청을 보내지 않는다
	private String profileImageUrl(User user) {
		return profileImageUrlOf(user.getProfileImageKey());
	}

	/** 프로필 이미지 key의 읽기 주소(Presigned GET). key가 없거나 저장소가 꺼져 있으면 null. 다른 기능(그룹 멤버 목록)도 쓴다. */
	public String profileImageUrlOf(String profileImageKey) {
		if (profileImageKey == null || !storage.enabled()) {
			return null;
		}
		return storage.presignRead(profileImageKey, readUrlTtl).toString();
	}
}
