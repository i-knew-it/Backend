package com.example.iknewit.ai;

// AI 응답에서 읽은 토큰 사용량
public record TokenUsage(int promptTokens, int completionTokens) {
}
