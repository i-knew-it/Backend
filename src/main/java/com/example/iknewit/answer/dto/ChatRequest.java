package com.example.iknewit.answer.dto;

/**
 * 채팅 메시지 전송 요청(답변 채팅과 자유 채팅 공통). content는 필수이고 앞뒤 공백을 뺀 1~500자여야 한다.
 * 본문 없이 호출하는 것도 content가 없는 것으로 보고 같은 400이 되도록, 값 검사는 어노테이션이 아니라 서비스에서 한다.
 */
public record ChatRequest(String content) {
}
