package com.example.iknewit.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * 채팅 대화의 한 발화. 답변 채팅에서 role이 USER인 내용은 프롬프트 주입 방어용 태그로 이미 감싸진 상태로 들어온다
 * (감싸는 일은 {@link ChatPromptBuilder}가 한다). 자유 채팅은 감싸지 않는다.
 */
public record ChatTurn(Role role, String content) {

	/**
	 * 대화는 USER 턴으로 시작해야 한다(AI 제공자의 규칙). 앞쪽의 ASSISTANT 턴은 뺀다. 이력을 최근 N개로 잘라 첫 턴이
	 * AI 응답이 된 경우, 그리고 AI가 먼저 질문을 던지던 예전 방식으로 저장된 대화에 대비한다.
	 */
	public static List<ChatTurn> startingWithUser(List<ChatTurn> turns) {
		int start = 0;
		while (start < turns.size() && turns.get(start).role() == Role.ASSISTANT) {
			start++;
		}
		return start == 0 ? turns : new ArrayList<>(turns.subList(start, turns.size()));
	}

	public enum Role {
		USER, ASSISTANT
	}

	public static ChatTurn user(String content) {
		return new ChatTurn(Role.USER, content);
	}

	public static ChatTurn assistant(String content) {
		return new ChatTurn(Role.ASSISTANT, content);
	}
}
