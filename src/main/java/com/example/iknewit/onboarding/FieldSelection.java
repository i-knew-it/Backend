package com.example.iknewit.onboarding;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.onboarding.dto.FieldLevelRequest;
import com.example.iknewit.question.ConceptTags;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 분야·수준 선택의 검증. 온보딩과 설정 변경이 같은 규칙을 쓴다: 13개 분야 중에서만, 중복 없이.
 * (1개 이상, 분야·수준 필수는 요청 DTO의 Bean Validation이 맡는다)
 */
public final class FieldSelection {

	private FieldSelection() {
	}

	public static void validate(List<FieldLevelRequest> fields) {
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
}
