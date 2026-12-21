package com.example.iknewit.ai;

/**
 * AI 피드백 분석 실패.
 * usage가 null이면 호출 자체가 실패해서 토큰을 쓰지 않은 것이고, 값이 있으면 호출은 성공했지만
 * 응답을 쓸 수 없는 경우(형식 오류 등)라 토큰은 이미 쓴 것이다 — 비용 기록에서 빠지면 안 된다.
 * 메시지에는 답변 원문이나 AI 응답 본문을 넣지 않는다(로그에 남지 않도록).
 */
public class AiFeedbackException extends RuntimeException {

	private final TokenUsage usage;

	public AiFeedbackException(String message, Throwable cause, TokenUsage usage) {
		super(message, cause);
		this.usage = usage;
	}

	public TokenUsage getUsage() {
		return usage;
	}
}
