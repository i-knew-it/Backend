package com.example.iknewit.ai;

import java.util.List;

/**
 * 피드백 분석 결과. usage는 응답에 토큰 정보가 없으면 null일 수 있다.
 */
public record FeedbackResult(List<FeedbackItem> items, TokenUsage usage) {
}
