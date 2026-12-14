package com.example.iknewit.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 프로필 이미지 업로드 주소 요청: 올릴 파일의 형식(image/png·image/jpeg·image/webp)과 크기(바이트, 2MB 이하). */
public record ProfileImageUploadRequest(
	@NotBlank(message = "이미지 형식을 입력해주세요.")
	String contentType,

	@NotNull(message = "이미지 크기를 입력해주세요.")
	Long size
) {
}
