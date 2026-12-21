package com.example.iknewit.answer;

/**
 * 답변이 DB에 커밋된 뒤 AI 분석을 시작하라는 신호. 답변 내용은 담지 않는다(분석 쪽이 DB에서 읽는다).
 * attempt는 이 분석 요청의 시도 번호다: 최초 제출은 0, 재시도를 선점하거나 답변을 수정할 때마다 1씩 올라간다
 * (answers.feedback_attempt). 분석은 결과를 기록할 때 "내 시도 번호가 아직 현재 번호인지" 확인해서,
 * 복구와 재시도·수정으로 이미 밀려난 오래된 분석이 새 시도(새 답변 내용)의 상태를 덮어쓰지 못하게 한다.
 */
public record AnswerSubmitted(String answerId, int attempt) {
}
