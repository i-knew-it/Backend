package com.example.iknewit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

// 실제 API는 호출하지 않고 ChatModel을 가짜로 바꿔 스트리밍 어댑터를 검증한다
class ClaudeChatServiceTest {

	private final ChatModel chatModel = mock(ChatModel.class);
	private final ClaudeChatService service = new ClaudeChatService(chatModel,
		new AiProperties("claude-haiku-5-5", 2048, new BigDecimal("0.10"), new BigDecimal("0.50")));

	private ChatResponse chunk(String text) {
		return ChatResponse.builder().generations(List.of(new Generation(new AssistantMessage(text)))).build();
	}

	// 정상 종료(end_turn)와 사용량을 담은 마지막 조각
	private ChatResponse lastChunk(String text, int promptTokens, int completionTokens) {
		return lastChunk(text, promptTokens, completionTokens, "end_turn");
	}

	// 종료 사유를 지정한 마지막 조각(실제 호출에서 확인: 마지막 조각에만 종료 사유와 사용량이 온다)
	private ChatResponse lastChunk(String text, int promptTokens, int completionTokens, String finishReason) {
		return ChatResponse.builder()
			.generations(List.of(new Generation(new AssistantMessage(text),
				ChatGenerationMetadata.builder().finishReason(finishReason).build())))
			.metadata(ChatResponseMetadata.builder().usage(new DefaultUsage(promptTokens, completionTokens)).build())
			.build();
	}

	// 정상 종료(end_turn)이지만 사용량은 없는 마지막 조각
	private ChatResponse endChunk(String text) {
		return ChatResponse.builder()
			.generations(List.of(new Generation(new AssistantMessage(text),
				ChatGenerationMetadata.builder().finishReason("end_turn").build())))
			.build();
	}

	private final List<ChatTurn> turns = List.of(ChatTurn.user("컨텍스트"), ChatTurn.assistant("첫 꼬리 질문"),
		ChatTurn.user("<user_message>내 답</user_message>"));

	@Test
	void 조각을_도착한_순서대로_전달하고_전체_텍스트와_마지막_조각의_사용량을_돌려준다() {
		when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(chunk("안"), chunk("녕"), lastChunk("하세요", 900, 40)));
		List<String> pieces = new ArrayList<>();

		ChatReply reply = service.stream("시스템", turns, pieces::add);

		assertThat(pieces).containsExactly("안", "녕", "하세요");
		assertThat(reply.text()).isEqualTo("안녕하세요");
		assertThat(reply.usage()).isEqualTo(new TokenUsage(900, 40));
	}

	@Test
	void 시스템_프롬프트와_대화를_역할대로_보내고_설정한_모델을_쓴다() {
		when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(lastChunk("응답", 10, 5)));

		service.stream("시스템 프롬프트", turns, piece -> { });

		ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
		verify(chatModel).stream(captor.capture());
		List<Message> messages = captor.getValue().getInstructions();
		assertThat(messages).extracting(Message::getMessageType)
			.containsExactly(MessageType.SYSTEM, MessageType.USER, MessageType.ASSISTANT, MessageType.USER);
		assertThat(messages).extracting(Message::getText)
			.containsExactly("시스템 프롬프트", "컨텍스트", "첫 꼬리 질문", "<user_message>내 답</user_message>");
		assertThat(captor.getValue().getOptions().getModel()).isEqualTo("claude-haiku-5-5");
		assertThat(captor.getValue().getOptions().getMaxTokens()).isEqualTo(2048);
	}

	@Test
	void 텍스트가_없는_조각은_건너뛴다() {
		when(chatModel.stream(any(Prompt.class)))
			.thenReturn(Flux.just(chunk(""), chunk("본문"), lastChunk("", 10, 5)));
		List<String> pieces = new ArrayList<>();

		ChatReply reply = service.stream("시스템", turns, pieces::add);

		assertThat(pieces).containsExactly("본문");
		assertThat(reply.text()).isEqualTo("본문");
	}

	@Test
	void 응답에_사용량이_없으면_usage는_null이다() {
		when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(endChunk("본문")));

		assertThat(service.stream("시스템", turns, piece -> { }).usage()).isNull();
	}

	@Test
	void 정상_종료_사유_stop_sequence도_받아들인다() {
		when(chatModel.stream(any(Prompt.class)))
			.thenReturn(Flux.just(chunk("본"), lastChunk("문", 10, 5, "stop_sequence")));

		assertThat(service.stream("시스템", turns, piece -> { }).text()).isEqualTo("본문");
	}

	@Test
	void 토큰_한도로_잘린_응답은_실패로_보고_이미_쓴_토큰을_담는다() {
		when(chatModel.stream(any(Prompt.class)))
			.thenReturn(Flux.just(chunk("잘린 "), lastChunk("응답", 900, 2048, "max_tokens")));

		assertThatThrownBy(() -> service.stream("시스템", turns, piece -> { }))
			.isInstanceOfSatisfying(AiFeedbackException.class, e -> {
				assertThat(e.getUsage()).isEqualTo(new TokenUsage(900, 2048));
				assertThat(e.getMessage()).contains("max_tokens");
			});
	}

	@Test
	void 종료_신호_없이_스트림이_끝나면_실패로_보고_받은_사용량을_담는다() {
		// 종료 사유가 없는 조각만 오고 정상적으로 끝난 것처럼 완료되는 스트림(중간에 끊긴 경우)
		when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(chunk("반쯤 온 "), chunk("응답")));

		assertThatThrownBy(() -> service.stream("시스템", turns, piece -> { }))
			.isInstanceOfSatisfying(AiFeedbackException.class, e -> assertThat(e.getUsage()).isNull());
	}

	@Test
	void 빈_응답이면_이미_쓴_토큰을_담아_예외다() {
		when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(chunk(""), lastChunk("  ", 900, 3)));

		assertThatThrownBy(() -> service.stream("시스템", turns, piece -> { }))
			.isInstanceOfSatisfying(AiFeedbackException.class,
				e -> assertThat(e.getUsage()).isEqualTo(new TokenUsage(900, 3)));
	}

	@Test
	void 호출이_중간에_실패하면_AI_호출_실패_예외이고_사용량은_알_수_없다() {
		when(chatModel.stream(any(Prompt.class)))
			.thenReturn(Flux.concat(Flux.just(chunk("안")), Flux.error(new IllegalStateException("연결 끊김"))));
		List<String> pieces = new ArrayList<>();

		// 오류가 오면 아직 읽지 않은 조각보다 오류가 먼저 전달될 수 있다(Reactor 동작). 어느 쪽이든 호출이 실패한 것이라
		// 아무것도 저장하지 않으므로, 받은 조각 수는 보장하지 않고 "실패로 끝난다"만 확인한다
		assertThatThrownBy(() -> service.stream("시스템", turns, pieces::add))
			.isInstanceOfSatisfying(AiFeedbackException.class, e -> {
				assertThat(e.getUsage()).isNull();
				assertThat(e.getMessage()).doesNotContain("연결 끊김");
			});
		assertThat(pieces.size()).isLessThanOrEqualTo(1);
	}

	@Test
	void 사용량을_받은_뒤에_실패하면_그_사용량을_예외에_담는다() {
		// 사용량이 담긴 조각을 먼저 받고, 잠시 뒤 오류가 오는 응답(오류가 먼저 전달되는 Reactor 동작을 피하려고 지연시킨다)
		when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.concat(
			Flux.just(lastChunk("안녕", 900, 40)),
			Flux.<ChatResponse>error(new IllegalStateException("연결 끊김")).delaySubscription(Duration.ofMillis(300))));

		assertThatThrownBy(() -> service.stream("시스템", turns, piece -> { }))
			.isInstanceOfSatisfying(AiFeedbackException.class,
				e -> assertThat(e.getUsage()).isEqualTo(new TokenUsage(900, 40)));
	}

	@Test
	void 텍스트와_사용량이_함께_온_조각에서_받는_쪽이_중단해도_그_사용량을_담는다() {
		when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(lastChunk("마지막 조각", 900, 40)));

		assertThatThrownBy(() -> service.stream("시스템", turns, piece -> {
			throw new ChatStreamAbortedException("연결 종료", null);
		})).isInstanceOfSatisfying(ChatStreamAbortedException.class,
			e -> assertThat(e.getUsage()).isEqualTo(new TokenUsage(900, 40)));
	}

	@Test
	void 사용량을_받기_전에_중단하면_사용량은_null이다() {
		when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(chunk("안"), lastChunk("녕", 900, 40)));

		assertThatThrownBy(() -> service.stream("시스템", turns, piece -> {
			throw new ChatStreamAbortedException("연결 종료", null);
		})).isInstanceOfSatisfying(ChatStreamAbortedException.class, e -> assertThat(e.getUsage()).isNull());
	}

	@Test
	void 스트림을_시작하지_못해도_AI_호출_실패다() {
		when(chatModel.stream(any(Prompt.class))).thenThrow(new IllegalStateException("키 오류"));

		assertThatThrownBy(() -> service.stream("시스템", turns, piece -> { }))
			.isInstanceOf(AiFeedbackException.class);
	}

	@Test
	void 받는_쪽이_중단하면_AI_호출을_끊고_그_예외를_그대로_전달한다() {
		AtomicBoolean cancelled = new AtomicBoolean(false);
		// 아직 한참 더 오는 응답: 받는 쪽이 끊으면 수신이 취소되어야 토큰을 더 쓰지 않는다
		when(chatModel.stream(any(Prompt.class))).thenReturn(
			Flux.range(1, 1000).map(i -> chunk("조각" + i)).doOnCancel(() -> cancelled.set(true)));
		List<String> pieces = new ArrayList<>();

		assertThatThrownBy(() -> service.stream("시스템", turns, piece -> {
			pieces.add(piece);
			if (pieces.size() == 2) {
				throw new ChatStreamAbortedException("연결 종료", null);
			}
		})).isInstanceOf(ChatStreamAbortedException.class);

		assertThat(pieces).hasSize(2);
		assertThat(cancelled).isTrue();
	}
}
