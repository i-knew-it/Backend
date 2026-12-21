package com.example.iknewit.user.dto;

import jakarta.validation.constraints.NotBlank;

/** 업로드를 마친 key(업로드 주소 응답의 key 그대로). */
public record ProfileImageConfirmRequest(
	@NotBlank(message = "업로드한 이미지 정보가 필요합니다.")
	String key
) {
}
