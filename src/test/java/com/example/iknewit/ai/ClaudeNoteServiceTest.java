package com.example.iknewit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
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

// 실제 API는 호출하지 않고 ChatModel을 가짜로 바꿔 검증한다
class ClaudeNoteServiceTest {

	private static final String NOTE = "## 프로세스와 스레드\n날짜: 2026-12-03 | 분야: OS | 수준: BEGINNER";

	private final ChatModel chatModel = mock(ChatModel.class);
	private final ClaudeNoteService service = new ClaudeNoteService(chatModel,
		new AiProperties("claude-haiku-5-5", 2048, new BigDecimal("0.10"), new BigDecimal("0.50")),
		new NoteProperties(4096));

	private ChatResponse response(String text, String finishReason, Integer promptTokens, Integer completionTokens) {
		ChatResponseMetadata.Builder metadata = ChatResponseMetadata.builder();
		if (promptTokens != null && completionTokens != null) {
			metadata.usage(new DefaultUsage(promptTokens, completionTokens));
		}
		ChatGenerationMetadata.Builder generationMetadata = ChatGenerationMetadata.builder();
		if (finishReason != null) {
			generationMetadata.finishReason(finishReason);
		}
		return ChatResponse.builder()
			.generations(List.of(new Generation(new AssistantMessage(text), generationMetadata.build())))
			.metadata(metadata.build())
			.build();
	}

	private NoteResult generate() {
		return service.generate("시스템 프롬프트", "유저 프롬프트");
	}

	@Test
	void 응답을_노트_본문과_토큰_사용량으로_돌려준다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response("  " + NOTE + "\n", "end_turn", 900, 600));

		NoteResult result = generate();

		assertThat(result.content()).isEqualTo(NOTE);
		assertThat(result.usage()).isEqualTo(new TokenUsage(900, 600));
	}

	@Test
	void 시스템_프롬프트와_유저_프롬프트를_보내고_설정한_모델과_노트용_최대_토큰을_쓴다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response(NOTE, "end_turn", 10, 5));

		generate();

		ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
		verify(chatModel).call(captor.capture());
		List<Message> messages = captor.getValue().getInstructions();
		assertThat(messages).extracting(Message::getMessageType).containsExactly(MessageType.SYSTEM, MessageType.USER);
		assertThat(messages.get(0).getText()).isEqualTo("시스템 프롬프트");
		assertThat(messages.get(1).getText()).isEqualTo("유저 프롬프트");
		assertThat(captor.getValue().getOptions().getModel()).isEqualTo("claude-haiku-5-5");
		// 피드백(2048)이 아니라 노트용 최대 토큰이다
		assertThat(captor.getValue().getOptions().getMaxTokens()).isEqualTo(4096);
	}

	@Test
	void 토큰_한도로_잘린_응답은_예외이고_이미_쓴_토큰을_담는다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response(NOTE, "max_tokens", 900, 4096));

		assertThatThrownBy(this::generate)
			.isInstanceOfSatisfying(AiFeedbackException.class, e -> {
				assertThat(e.getMessage()).contains("max_tokens");
				assertThat(e.getUsage()).isEqualTo(new TokenUsage(900, 4096));
			});
	}

	@Test
	void 종료_사유가_정상이_아닌_다른_값도_예외다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response(NOTE, "refusal", 900, 10));

		assertThatThrownBy(this::generate).isInstanceOf(AiFeedbackException.class);
	}

	@Test
	void 종료_사유_정보가_없는_응답은_통째로_온_것이라_받아들인다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response(NOTE, null, 900, 600));

		assertThat(generate().content()).isEqualTo(NOTE);
	}

	@Test
	void 종료_사유가_빈_문자열이거나_공백이어도_정보_없음으로_보고_받아들인다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response(NOTE, "", 900, 600));
		assertThat(generate().content()).isEqualTo(NOTE);

		when(chatModel.call(any(Prompt.class))).thenReturn(response(NOTE, "  ", 900, 600));
		assertThat(generate().content()).isEqualTo(NOTE);
	}

	@Test
	void 호출이_실패하면_토큰_정보_없이_예외다() {
		when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("연결 실패"));

		assertThatThrownBy(this::generate)
			.isInstanceOfSatisfying(AiFeedbackException.class, e -> assertThat(e.getUsage()).isNull());
	}

	@Test
	void 응답이_비어_있으면_이미_쓴_토큰을_예외에_담는다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response("   ", "end_turn", 900, 3));

		assertThatThrownBy(this::generate)
			.isInstanceOfSatisfying(AiFeedbackException.class,
				e -> assertThat(e.getUsage()).isEqualTo(new TokenUsage(900, 3)));
	}

	@Test
	void 응답_자체가_null이면_예외다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(null);

		assertThatThrownBy(this::generate)
			.isInstanceOfSatisfying(AiFeedbackException.class, e -> assertThat(e.getUsage()).isNull());
	}

	@Test
	void 응답에_토큰_정보가_없으면_결과의_usage는_null이다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response(NOTE, "end_turn", null, null));

		assertThat(generate().usage()).isNull();
	}
}
