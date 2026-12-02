package com.example.iknewit.ai;

import com.example.iknewit.answer.Judgment;

/**
 * AI가 내린 판정 1건.
 * targetText: CORRECT·WRONG은 사용자 답변 중 해당 부분, MISSING·UNCERTAIN은 null
 */
public record FeedbackItem(Judgment judgment, String targetText, String reason) {
}
