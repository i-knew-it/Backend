package com.example.iknewit.ai;

import java.util.Map;

/**
 * 답변을 채점 기준에 따라 평가하는 AI 제공자 추상화. 현재 구현은 {@link ClaudeService}이다.
 * 소비자가 이 인터페이스를 타입으로 주입받으므로, 다른 제공자를 구현만 추가하면 같은 타입 빈이 2개가 되어
 * 앱이 기동에 실패한다. 교체하려면 {@link ClaudeService}의 {@code @Service}를 제거하거나 새 구현에
 * {@code @Primary}를 붙여야 한다(절차 전체는 CLAUDE.md "AI 연동 방식" 참고).
 * 개인정보 보호를 위해 질문, 채점 기준, 답변 텍스트만 받는다(이름·이메일 등은 넘기지 않는다).
 */
public interface AiFeedbackService {

	/**
	 * @throws AiFeedbackException 호출 실패 또는 응답 형식 오류. 토큰을 이미 썼다면 예외의 usage에 담긴다
	 */
	FeedbackResult analyze(String questionContent, Map<String, Object> evaluationCriteria, String answerContent);
}
