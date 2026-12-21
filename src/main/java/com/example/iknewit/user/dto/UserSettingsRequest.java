package com.example.iknewit.user.dto;

import com.example.iknewit.onboarding.dto.FieldLevelRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 학습 설정 변경. 보낸 항목만 바꾼다(지금은 fields 하나). fields를 보내면 분야 목록 전체를 이 목록으로 바꾼다:
 * 없던 분야는 추가, 빠진 분야는 제거, 있던 분야는 수준만 바꾼다.
 * 순서: 기존 분야는 처음 고른 순서를 유지하고(요청 순서로 바꾸지 않는다), 새 분야는 요청 순서대로 뒤에 붙는다. 검증은 온보딩과 같다(1개 이상, 13개 분야, 중복 없음).
 */
public record UserSettingsRequest(
	@Size(min = 1, message = "분야를 1개 이상 선택해주세요.")
	List<@NotNull(message = "분야 정보가 올바르지 않습니다.") @Valid FieldLevelRequest> fields
) {
}
