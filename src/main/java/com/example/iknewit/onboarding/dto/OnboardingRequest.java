package com.example.iknewit.onboarding.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;
import java.util.List;

public record OnboardingRequest(
	@NotEmpty(message = "분야를 1개 이상 선택해주세요.")
	List<@NotNull(message = "분야 정보가 올바르지 않습니다.") @Valid FieldLevelRequest> fields,

	// "09:00" 형식. 없으면 알림을 끈 상태로 저장한다
	LocalTime notifyAt,

	// IANA 타임존(예: Asia/Seoul). 없으면 기존 값을 유지한다
	String timezone
) {
}
