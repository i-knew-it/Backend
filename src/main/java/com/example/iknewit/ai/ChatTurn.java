package com.example.iknewit.ai;

/**
 * 꼬리 질문 대화의 한 발화. role이 USER인 내용은 프롬프트 주입 방어용 태그로 이미 감싸진 상태로 들어온다
 * (감싸는 일은 {@link ChatPromptBuilder}가 한다).
 */
public record ChatTurn(Role role, String content) {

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
