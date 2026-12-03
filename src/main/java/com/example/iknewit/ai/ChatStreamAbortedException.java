package com.example.iknewit.ai;

/**
 * 스트리밍을 받는 쪽(예: 클라이언트가 연결을 끊음)이 더 받을 수 없어서 AI 호출을 중단해야 할 때 던진다.
 * AI 제공자의 실패가 아니므로 {@link AiFeedbackException}과 구분한다.
 * 중단되기 전에 AI에게서 토큰 사용량을 받았다면 함께 담아서, 호출한 쪽이 이미 쓴 토큰을 비용 기록에 남길 수 있게 한다
 * (받기 전에 끊겼다면 null).
 */
public class ChatStreamAbortedException extends RuntimeException {

	private final TokenUsage usage;

	public ChatStreamAbortedException(String message, Throwable cause) {
		this(message, cause, null);
	}

	public ChatStreamAbortedException(String message, Throwable cause, TokenUsage usage) {
		super(message, cause);
		this.usage = usage;
	}

	public TokenUsage getUsage() {
		return usage;
	}
}
