package com.example.iknewit.question;

/**
 * 오늘 사용자에게 배정된 질문의 최소 정보(알림처럼 답변 여부·채점 기준이 필요 없는 곳에서 쓴다). 채점 기준은 담지 않는다.
 */
public record TodayQuestion(String questionId, String content) {
}
