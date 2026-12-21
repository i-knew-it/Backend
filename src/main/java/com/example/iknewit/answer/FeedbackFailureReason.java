package com.example.iknewit.answer;

import lombok.Getter;

/**
 * AI 피드백이 FAILED가 된 원인. 서버가 사용자에게 보여 줄 message를 직접 내려주는 방침이라 문구를 여기서 정한다.
 * 문구에는 내부 예외 메시지·AI 응답·답변 원문을 넣지 않는다(고정 문구만).
 */
@Getter
public enum FeedbackFailureReason {

	AI_UNAVAILABLE("AI와 통신하지 못했습니다. 잠시 후 다시 시도해주세요."),
	AI_RESPONSE_INVALID("AI가 올바른 피드백을 만들지 못했습니다. 다시 시도해주세요."),
	ANALYSIS_INTERRUPTED("분석이 중간에 끊겼습니다. 다시 시도해주세요."),
	INTERNAL_ERROR("분석 중 오류가 발생했습니다. 다시 시도해주세요.");

	// 원인이 기록되지 않은 FAILED(이 값을 도입하기 전에 실패한 답변 등)에 쓰는 문구
	public static final String FALLBACK_MESSAGE = "AI 분석에 실패했습니다. 다시 시도해주세요.";

	private final String message;

	FeedbackFailureReason(String message) {
		this.message = message;
	}
}
