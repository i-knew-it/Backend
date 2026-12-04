package com.example.iknewit.answer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.iknewit.ai.AiChatService;
import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.ChatStreamAbortedException;
import com.example.iknewit.ai.ChatTurn;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.dto.ChatMessageResponse;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 스트림 진행 중 실패했을 때 이미 쓴 토큰의 사용량이 정확히 한 번만(또는 기록할 값이 없으면 한 번도) 기록되는지 검증한다.
 * DB 없이 가짜 StreamableChat으로 확인한다(실제 저장·SSE 동작은 ChatApiTest, FreeChatApiTest). 답변 채팅과 자유 채팅이
 * 같은 ChatStreamer를 쓰므로 여기서는 구현과 무관하게 StreamableChat 계약만 본다. 모든 검증은 스트림 작업이 끝난 뒤에 한다.
 */
class ChatStreamerTest {

	private static final TokenUsage USAGE = new TokenUsage(900, 40);

	private final AiChatService aiChatService = mock(AiChatService.class);
	private final StreamableChat chat = mock(StreamableChat.class);
	private ChatStreamer streamer;

	@BeforeEach
	void setUp() {
		when(chat.logKey()).thenReturn("answer=answer-1");
		when(chat.systemPrompt()).thenReturn("시스템 프롬프트");
		when(chat.turns()).thenReturn(List.of(ChatTurn.user("질문")));
		streamer = new ChatStreamer(aiChatService);
	}

	@AfterEach
	void tearDown() {
		streamer.shutdown();
	}

	// 스트림을 시작하고 작업이 끝날 때까지 기다린다: AI가 호출된 것을 확인(작업이 시작됨)한 뒤, 처리 중인 작업이 0이 될 때까지
	private void runToCompletion(SseEmitter emitter) throws Exception {
		streamer.start("user-1", chat, emitter);
		verify(aiChatService, timeout(5000)).stream(anyString(), anyList(), any());
		long deadline = System.currentTimeMillis() + 5000;
		while (streamer.activeStreams() > 0 && System.currentTimeMillis() < deadline) {
			Thread.sleep(10);
		}
		assertThat(streamer.activeStreams()).as("스트림 작업이 5초 안에 끝나야 한다").isZero();
	}

	private void runToCompletion() throws Exception {
		runToCompletion(new SseEmitter(60_000L));
	}

	@Test
	void 구현이_준비한_시스템_프롬프트와_대화를_그대로_AI에_보낸다() throws Exception {
		when(aiChatService.stream(anyString(), anyList(), any())).thenReturn(new ChatReply("응답", USAGE));
		when(chat.commit(eq("user-1"), any(), any())).thenReturn(mock(ChatMessageResponse.class));

		runToCompletion();

		verify(aiChatService).stream(eq("시스템 프롬프트"), eq(List.of(ChatTurn.user("질문"))), any());
	}

	@Test
	void 사용량을_받은_뒤_스트림이_중단되면_그_사용량을_한_번_기록한다() throws Exception {
		when(aiChatService.stream(anyString(), anyList(), any()))
			.thenThrow(new ChatStreamAbortedException("연결 종료", null, USAGE));

		runToCompletion();

		verify(chat, times(1)).recordUsage(USAGE);
		verify(chat, never()).commit(any(), any(), any());
	}

	@Test
	void 사용량을_받기_전에_중단되면_기록하지_않는다() throws Exception {
		when(aiChatService.stream(anyString(), anyList(), any()))
			.thenThrow(new ChatStreamAbortedException("연결 종료", null));

		runToCompletion();

		verify(chat, never()).recordUsage(any());
		verify(chat, never()).commit(any(), any(), any());
	}

	@Test
	void 응답을_다_받은_뒤_저장이_예외로_실패하면_사용량을_한_번_기록한다() throws Exception {
		when(aiChatService.stream(anyString(), anyList(), any())).thenReturn(new ChatReply("응답", USAGE));
		when(chat.commit(eq("user-1"), any(), any())).thenThrow(new IllegalStateException("DB 오류"));

		runToCompletion();

		verify(chat, times(1)).commit(eq("user-1"), any(), any());
		verify(chat, times(1)).recordUsage(USAGE);
	}

	@Test
	void 저장이_끝난_뒤_완료_이벤트_전송이_실패해도_사용량을_다시_기록하지_않는다() throws Exception {
		when(aiChatService.stream(anyString(), anyList(), any())).thenReturn(new ChatReply("응답", USAGE));
		// 저장은 성공한다(사용량은 commit 안에서 기록되므로 ChatStreamer는 기록하지 않아야 한다)
		when(chat.commit(eq("user-1"), any(), any())).thenReturn(mock(ChatMessageResponse.class));
		// 저장 뒤에 보내는 done 이벤트만 실패한다(클라이언트가 이미 떠난 상황)
		SseEmitter emitter = mock(SseEmitter.class);
		doThrow(new IOException("연결 끊김")).when(emitter).send(any(SseEmitter.SseEventBuilder.class));

		runToCompletion(emitter);

		verify(chat, times(1)).commit(eq("user-1"), any(), any());
		verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
		verify(chat, never()).recordUsage(any());
	}
}
