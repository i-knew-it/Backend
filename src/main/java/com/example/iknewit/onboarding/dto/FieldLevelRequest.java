package com.example.iknewit.onboarding.dto;

import com.example.iknewit.common.LevelType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record FieldLevelRequest(
	@NotBlank(message = "분야를 입력해주세요.")
	String conceptTag,

	@NotNull(message = "수준을 선택해주세요.")
	LevelType level
) {
}
