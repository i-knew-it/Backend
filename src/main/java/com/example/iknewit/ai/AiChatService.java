package com.example.iknewit.ai;

import java.util.List;
import java.util.function.Consumer;

/**
 * 채팅 대화용 AI 제공자 추상화(답변 채팅과 자유 채팅이 같이 쓴다). 현재 구현은 {@link ClaudeChatService}이다.
 * 피드백 분석({@link AiFeedbackService})과 요구가 달라(JSON 판정 vs 여러 턴의 스트리밍 대화) 인터페이스를 따로 둔다.
 * 개인정보 보호를 위해 질문, 답변, 피드백 요약, 대화 내용만 받는다(이름·이메일 등은 넘기지 않는다).
 */
public interface AiChatService {

	/**
	 * 대화를 이어 AI 응답을 스트리밍한다. 조각이 도착할 때마다 onText를 부르고, 끝나면 전체 텍스트와 사용량을 돌려준다.
	 * onText가 예외를 던지면(예: 클라이언트가 연결을 끊음) AI 호출을 즉시 중단하고 그 예외를 그대로 전달한다.
	 *
	 * @param systemPrompt 역할 안내와 (답변 채팅이면) 질문·답변·피드백 요약 맥락이 담긴 시스템 프롬프트
	 * @param turns 시스템 프롬프트를 제외한 대화 전체. 항상 USER 턴으로 시작하고 USER와 ASSISTANT가 번갈아 온다
	 * @throws AiFeedbackException 호출 실패 또는 빈 응답. 토큰을 이미 썼다면 예외의 usage에 담긴다
	 */
	ChatReply stream(String systemPrompt, List<ChatTurn> turns, Consumer<String> onText);
}
