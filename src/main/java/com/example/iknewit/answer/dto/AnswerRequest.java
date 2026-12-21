package com.example.iknewit.answer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AnswerRequest(
	@NotBlank(message = "질문 ID가 필요합니다.")
	String questionId,

	// 공백만 입력한 경우도 ANSWER_TOO_SHORT로 안내하려고 길이 검사는 서비스에서 한다 (null만 형식 오류)
	// 상한은 저장 크기와 AI 입력 비용을 막기 위한 값이다 (최소 길이는 서비스에서 trim 후 검사)
	@NotNull(message = "답변 내용이 필요합니다.")
	@Size(max = 500, message = "답변은 500자 이하로 입력해주세요.")
	String content
) {
}
