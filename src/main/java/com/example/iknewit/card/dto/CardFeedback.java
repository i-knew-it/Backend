package com.example.iknewit.card.dto;

import com.example.iknewit.answer.Judgment;

/** 카드 뒷면의 피드백 한 줄. targetText는 답변에서 해당하는 부분(CORRECT·WRONG만 있고 MISSING은 null). */
public record CardFeedback(Judgment judgment, String targetText, String reason) {
}
