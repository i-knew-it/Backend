package com.example.iknewit.answer.dto;

/**
 * 꼬리 질문 메시지 전송 요청. content는 대화를 시작하는 첫 호출에서만 생략할 수 있다(AI가 먼저 첫 꼬리 질문을 한다).
 * 값 검사(길이, 빈 값)는 대화가 시작됐는지에 따라 달라져서 서비스에서 한다.
 */
public record ChatRequest(String content) {
}
