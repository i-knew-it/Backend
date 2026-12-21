package com.example.iknewit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.iknewit.answer.Judgment;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

// 실제 API는 호출하지 않고 ChatModel을 가짜로 바꿔 검증한다
class ClaudeServiceTest {

	private static final String VALID_JSON = """
		{"items":[{"judgment":"CORRECT","targetText":"스레드는 메모리를 공유합니다","reason":"정확합니다."},
		          {"judgment":"MISSING","targetText":null,"reason":"컨텍스트 스위칭 설명이 없습니다."}]}""";

	private final ChatModel chatModel = mock(ChatModel.class);
	private final ClaudeService service = new ClaudeService(chatModel,
		new AiProperties("claude-haiku-5-5", 2048, new BigDecimal("0.10"), new BigDecimal("0.50")),
		new FeedbackPromptBuilder(), new FeedbackResponseParser());

	private ChatResponse response(String text, Integer promptTokens, Integer completionTokens) {
		ChatResponseMetadata.Builder metadata = ChatResponseMetadata.builder();
		if (promptTokens != null && completionTokens != null) {
			metadata.usage(new DefaultUsage(promptTokens, completionTokens));
		}
		return ChatResponse.builder()
			.generations(List.of(new Generation(new AssistantMessage(text))))
			.metadata(metadata.build())
			.build();
	}

	private FeedbackResult analyze() {
		return service.analyze("프로세스와 스레드의 차이는?", Map.of("mustInclude", List.of("메모리 독립성")), "스레드는 메모리를 공유합니다.");
	}

	@Test
	void 응답을_판정_항목과_토큰_사용량으로_돌려준다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response(VALID_JSON, 1200, 300));

		FeedbackResult result = analyze();

		assertThat(result.items()).extracting(FeedbackItem::judgment).containsExactly(Judgment.CORRECT, Judgment.MISSING);
		assertThat(result.usage()).isEqualTo(new TokenUsage(1200, 300));
	}

	@Test
	void 시스템_프롬프트와_사용자_프롬프트를_보내고_설정한_모델을_쓴다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response(VALID_JSON, 10, 5));

		analyze();

		ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
		verify(chatModel).call(captor.capture());
		List<Message> messages = captor.getValue().getInstructions();
		assertThat(messages).extracting(Message::getMessageType).containsExactly(MessageType.SYSTEM, MessageType.USER);
		assertThat(messages.get(1).getText()).contains("[질문] 프로세스와 스레드의 차이는?").contains("스레드는 메모리를 공유합니다.");
		assertThat(captor.getValue().getOptions().getModel()).isEqualTo("claude-haiku-5-5");
		assertThat(captor.getValue().getOptions().getMaxTokens()).isEqualTo(2048);
	}

	@Test
	void 호출이_실패하면_토큰_정보_없이_예외다() {
		when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("연결 실패"));

		assertThatThrownBy(this::analyze)
			.isInstanceOfSatisfying(AiFeedbackException.class, e -> assertThat(e.getUsage()).isNull());
	}

	@Test
	void 응답_형식이_틀리면_이미_쓴_토큰을_예외에_담는다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response("JSON이 아닌 응답", 1200, 40));

		assertThatThrownBy(this::analyze)
			.isInstanceOfSatisfying(AiFeedbackException.class,
				e -> assertThat(e.getUsage()).isEqualTo(new TokenUsage(1200, 40)));
	}

	@Test
	void 응답에_토큰_정보가_없으면_결과의_usage는_null이다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(response(VALID_JSON, null, null));

		assertThat(analyze().usage()).isNull();
	}

	@Test
	void 응답_자체가_null이면_예외다() {
		when(chatModel.call(any(Prompt.class))).thenReturn(null);

		assertThatThrownBy(this::analyze)
			.isInstanceOfSatisfying(AiFeedbackException.class, e -> assertThat(e.getUsage()).isNull());
	}
}
