package com.example.iknewit.ai;

/**
 * 스트리밍이 끝난 뒤의 AI 응답 전체. usage는 응답에 토큰 정보가 없으면 null일 수 있다.
 */
public record ChatReply(String text, TokenUsage usage) {
}
