package com.example.iknewit.ai;

import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

/**
 * Claude(Anthropic)로 답변을 평가한다. 모델은 설정(ai.feedback.model)에서 읽으므로 코드 변경 없이 바꿀 수 있다.
 * 호출 실패와 응답 형식 오류는 {@link AiFeedbackException}으로 통일하고, 토큰을 이미 썼다면 사용량을 함께 담는다.
 * 꼬리 질문 대화는 요구가 달라(여러 턴, 스트리밍) {@link ClaudeChatService}가 따로 맡는다.
 */
@Service
public class ClaudeService implements AiFeedbackService {

	private final ChatModel chatModel;
	private final AiProperties properties;
	private final FeedbackPromptBuilder promptBuilder;
	private final FeedbackResponseParser responseParser;

	public ClaudeService(ChatModel chatModel, AiProperties properties, FeedbackPromptBuilder promptBuilder,
		FeedbackResponseParser responseParser) {
		this.chatModel = chatModel;
		this.properties = properties;
		this.promptBuilder = promptBuilder;
		this.responseParser = responseParser;
	}

	@Override
	public FeedbackResult analyze(String questionContent, Map<String, Object> evaluationCriteria,
		String answerContent) {
		Prompt prompt = new Prompt(
			List.of(new SystemMessage(promptBuilder.systemPrompt()),
				new UserMessage(promptBuilder.userPrompt(questionContent, evaluationCriteria, answerContent))),
			ClaudeSupport.options(properties));

		ChatResponse response;
		try {
			response = chatModel.call(prompt);
		} catch (RuntimeException e) {
			// 호출 자체가 실패했으므로 토큰 정보가 없다
			throw new AiFeedbackException("AI 호출에 실패했습니다.", e, null);
		}
		if (response == null) {
			throw new AiFeedbackException("AI 응답이 비어 있습니다.", null, null);
		}

		// 여기부터는 호출이 성공한 것이라 응답을 못 쓰더라도 토큰은 이미 썼다
		TokenUsage usage = ClaudeSupport.usageOf(response);
		try {
			return new FeedbackResult(responseParser.parse(textOf(response)), usage);
		} catch (InvalidFeedbackResponseException e) {
			throw new AiFeedbackException("AI 응답 형식이 올바르지 않습니다: " + e.getMessage(), e, usage);
		}
	}

	// 텍스트가 있는 마지막 생성 결과를 쓴다
	private String textOf(ChatResponse response) {
		String text = null;
		for (Generation generation : response.getResults()) {
			String candidate = generation.getOutput() != null ? generation.getOutput().getText() : null;
			if (candidate != null && !candidate.isBlank()) {
				text = candidate;
			}
		}
		return text;
	}
}
