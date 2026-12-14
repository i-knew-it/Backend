package com.example.iknewit.stats.dto;

/**
 * 분야별 성취도. learnedCount는 학습을 완료한 답변 수, correct·missing·wrong은 그 답변들의 피드백 판정 수(판단 보류 제외)이고
 * accuracy = correct / (correct + missing + wrong)를 소수 둘째 자리까지 반올림한 값이다(판정이 없으면 null).
 */
public record FieldStat(String conceptTag, long learnedCount, long correct, long missing, long wrong, Double accuracy) {
}
