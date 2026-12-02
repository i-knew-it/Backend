package com.example.iknewit.answer;

// 답변이 DB에 커밋된 뒤 AI 분석을 시작하라는 신호. 답변 내용은 담지 않는다(분석 쪽이 DB에서 읽는다)
public record AnswerSubmitted(String answerId) {
}
