package com.example.iknewit.answer;

import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.ChatTurn;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.dto.ChatMessageResponse;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * {@link ChatStreamer}가 스트림 하나를 끝내는 데 필요한 것: AI에 보낼 내용, 응답 저장, 사용량 기록.
 * 답변 채팅({@link ChatService})과 자유 채팅({@code FreeChatService})이 각자 구현해서, 스트리밍·종료·저장 경합·
 * 동시 스트림 제한 같은 까다로운 부분을 한곳에서 같이 쓴다. 검증과 대화 구성은 구현 쪽이 스트림을 열기 전에 끝낸다.
 */
public interface StreamableChat {

	// 로그에 남기는 식별자(답변 id 등). 사용자 이름·이메일이나 대화 내용을 담지 않는다
	String logKey();

	String systemPrompt();

	// 시스템 프롬프트를 제외한 대화 전체. 항상 USER 턴으로 시작한다
	List<ChatTurn> turns();

	/**
	 * AI 응답이 모두 도착한 뒤 사용자 메시지와 AI 메시지를 한 트랜잭션으로 저장하고 사용량을 기록한다.
	 * claimWrite는 잠금을 얻고 검증을 마친 뒤 첫 저장 직전에 한 번 호출된다. false를 돌려주면(받는 쪽이 이미 종료됨)
	 * 아무것도 저장하지 않고 ChatStreamAbortedException을 던져야 한다.
	 */
	ChatMessageResponse commit(String userId, ChatReply reply, BooleanSupplier claimWrite);

	// 응답을 저장하지 못했지만 토큰은 이미 쓴 경우의 사용량 기록
	void recordUsage(TokenUsage usage);
}
