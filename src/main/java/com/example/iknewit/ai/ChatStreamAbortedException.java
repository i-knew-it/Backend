package com.example.iknewit.ai;

/**
 * 스트리밍을 받는 쪽(예: 클라이언트가 연결을 끊음)이 더 받을 수 없어서 AI 호출을 중단해야 할 때 던진다.
 * AI 제공자의 실패가 아니므로 {@link AiFeedbackException}과 구분한다.
 */
public class ChatStreamAbortedException extends RuntimeException {

	public ChatStreamAbortedException(String message, Throwable cause) {
		super(message, cause);
	}
}
