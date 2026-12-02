package com.example.iknewit.ai;

import java.util.Map;

/**
 * 답변을 채점 기준에 따라 평가하는 AI 제공자 추상화. 현재 구현은 {@link ClaudeService}이고,
 * 다른 제공자(OpenAI 등)는 이 인터페이스를 구현해 빈으로 등록하면 바꿔 끼울 수 있다.
 * 개인정보 보호를 위해 질문, 채점 기준, 답변 텍스트만 받는다(이름·이메일 등은 넘기지 않는다).
 */
public interface AiFeedbackService {

	/**
	 * @throws AiFeedbackException 호출 실패 또는 응답 형식 오류. 토큰을 이미 썼다면 예외의 usage에 담긴다
	 */
	FeedbackResult analyze(String questionContent, Map<String, Object> evaluationCriteria, String answerContent);
}
