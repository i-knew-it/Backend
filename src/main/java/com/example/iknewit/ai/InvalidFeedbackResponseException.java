package com.example.iknewit.ai;

// AI 응답이 약속한 JSON 형식이 아닐 때. 메시지에는 응답 본문을 넣지 않는다
public class InvalidFeedbackResponseException extends RuntimeException {

	public InvalidFeedbackResponseException(String reason) {
		super(reason);
	}
}
