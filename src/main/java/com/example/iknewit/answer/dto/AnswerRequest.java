package com.example.iknewit.answer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AnswerRequest(
	@NotBlank(message = "질문 ID가 필요합니다.")
	String questionId,

	// 공백만 입력한 경우도 ANSWER_TOO_SHORT로 안내하려고 길이 검사는 서비스에서 한다 (null만 형식 오류)
	@NotNull(message = "답변 내용이 필요합니다.")
	String content
) {
}
