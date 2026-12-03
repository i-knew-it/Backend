package com.example.iknewit.answer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.iknewit.ai.AiChatService;
import com.example.iknewit.ai.ChatPromptBuilder;
import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.ChatStreamAbortedException;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.dto.ChatMessageResponse;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * 스트림 진행 중 실패했을 때 이미 쓴 토큰의 사용량이 한 번만 기록되는지 검증한다. DB 없이 가짜 서비스로 확인한다
 * (실제 저장·SSE 동작은 ChatApiTest).
 */
class ChatStreamerTest {

	private static final TokenUsage USAGE = new TokenUsage(900, 40);

	private final AiChatService aiChatService = mock(AiChatService.class);
	private final ChatService chatService = mock(ChatService.class);
	private ChatStreamer streamer;

	private final ChatService.PreparedTurn turn = new ChatService.PreparedTurn("answer-1", null, null, List.of());

	@BeforeEach
	void setUp() {
		streamer = new ChatStreamer(aiChatService, chatService, new ChatPromptBuilder());
	}

	@AfterEach
	void tearDown() {
		streamer.shutdown();
	}

	@Test
	void 사용량을_받은_뒤_스트림이_중단되면_그_사용량을_한_번_기록한다() {
		when(aiChatService.stream(anyString(), anyList(), any()))
			.thenThrow(new ChatStreamAbortedException("연결 종료", null, USAGE));

		streamer.start("user-1", turn);

		verify(chatService, timeout(5000)).recordUsage("answer-1", USAGE);
		verify(chatService, never()).commit(any(), any(), any(), any());
	}

	@Test
	void 사용량을_받기_전에_중단되면_기록하지_않는다() throws Exception {
		when(aiChatService.stream(anyString(), anyList(), any()))
			.thenThrow(new ChatStreamAbortedException("연결 종료", null));

		streamer.start("user-1", turn);

		// 스레드가 끝난 뒤에도 기록이 없음을 확인하려고, 같은 사용자의 다음 요청이 받아들여질 때까지(점유 해제) 기다린다
		waitUntilFree("user-1");
		verify(chatService, never()).recordUsage(any(), any());
	}

	@Test
	void 응답을_다_받은_뒤_저장이_예외로_실패하면_사용량을_한_번_기록한다() {
		when(aiChatService.stream(anyString(), anyList(), any())).thenReturn(new ChatReply("응답", USAGE));
		when(chatService.commit(eq("user-1"), eq(turn), any(), any())).thenThrow(new IllegalStateException("DB 오류"));

		streamer.start("user-1", turn);

		verify(chatService, timeout(5000)).recordUsage("answer-1", USAGE);
	}

	@Test
	void 저장이_끝난_뒤의_실패에서는_사용량을_다시_기록하지_않는다() throws Exception {
		when(aiChatService.stream(anyString(), anyList(), any())).thenReturn(new ChatReply("응답", USAGE));
		// 저장은 성공한다(사용량은 commit 안에서 기록되므로 여기서는 호출하지 않는다)
		when(chatService.commit(eq("user-1"), eq(turn), any(), any()))
			.thenReturn(mock(ChatMessageResponse.class, Mockito.RETURNS_DEFAULTS));

		// emitter가 컨테이너에 연결되지 않은 상태라 전달은 실패할 수 있다. 어떤 경우든 저장 뒤라서 기록하지 않아야 한다
		streamer.start("user-1", turn);

		waitUntilFree("user-1");
		verify(chatService, never()).recordUsage(any(), any());
	}

	// 같은 사용자의 스트림 점유가 풀릴 때까지(= run이 끝날 때까지) 기다린다
	private void waitUntilFree(String userId) throws Exception {
		long deadline = System.currentTimeMillis() + 5000;
		while (System.currentTimeMillis() < deadline) {
			try {
				streamer.start(userId, turn);
				// 시작이 받아들여졌다 = 이전 스트림이 끝나 점유가 풀렸다. 이 호출이 만든 스트림도 끝나도록 잠시 기다린다
				Thread.sleep(200);
				return;
			} catch (com.example.iknewit.common.exception.ApiException e) {
				Thread.sleep(20);
			}
		}
		throw new AssertionError("스트림이 5초 안에 끝나지 않았습니다.");
	}
}
