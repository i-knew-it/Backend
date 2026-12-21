package com.example.iknewit.user.dto;

import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;

// 내 정보 응답. 비밀번호 해시, 소셜 제공자 ID, 삭제 시각 같은 내부 값은 노출하지 않는다
public record UserResponse(
	String id,
	String email,
	String nickname,
	AuthProvider provider,
	boolean onboardingCompleted,
	String timezone,
	StreakResponse streak,
	// 프로필 이미지 읽기 주소(짧은 Presigned GET, 기본 1시간). 이미지가 없거나 저장소가 꺼져 있으면 null
	String profileImageUrl
) {

	public static UserResponse from(User user, StreakResponse streak, String profileImageUrl) {
		return new UserResponse(user.getId(), user.getEmail(), user.getNickname(), user.getProvider(),
			user.isOnboardingCompleted(), user.getTimezone(), streak, profileImageUrl);
	}
}
