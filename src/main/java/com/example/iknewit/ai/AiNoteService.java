package com.example.iknewit.ai;

/**
 * 학습 노트(마크다운) 생성. 피드백 분석({@link AiFeedbackService})·꼬리 질문 대화({@link AiChatService})와
 * 인터페이스를 나눠서 제공자를 각각 따로 바꿀 수 있고, 한쪽을 가짜로 바꿔 테스트해도 다른 쪽이 영향받지 않는다.
 * 호출 실패, 빈 응답, 토큰 한도로 잘린 응답은 {@link AiFeedbackException}으로 던지고(잘린 노트는 저장하지 않는다),
 * 토큰을 이미 썼다면 사용량을 함께 담는다.
 */
public interface AiNoteService {

	NoteResult generate(String systemPrompt, String userPrompt);
}
