package com.example.iknewit.answer.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AnswerEditRequest(
	// 제출(AnswerRequest)과 같은 검증이다. 공백만 입력한 경우도 ANSWER_TOO_SHORT로 안내하려고 최소 길이는 서비스에서 trim 후 검사한다
	@NotNull(message = "답변 내용이 필요합니다.")
	@Size(max = 500, message = "답변은 500자 이하로 입력해주세요.")
	String content
) {
}
