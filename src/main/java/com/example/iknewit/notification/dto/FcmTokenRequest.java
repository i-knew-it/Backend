package com.example.iknewit.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FcmTokenRequest(
	// 브라우저가 FCM에서 받은 등록 토큰
	@NotBlank(message = "FCM 토큰을 입력해주세요.")
	@Size(max = 512, message = "FCM 토큰이 너무 깁니다.")
	String token,

	// 기기 구분용 표시(선택). 예: 브라우저·OS 이름
	@Size(max = 255, message = "기기 정보는 255자 이하로 입력해주세요.")
	String deviceInfo
) {
}
