package com.example.iknewit.stats;

import com.example.iknewit.answer.Judgment;

// 분야·판정별 개수 (JPQL select new용)
public record JudgmentCount(String conceptTag, Judgment judgment, Long count) {
}
