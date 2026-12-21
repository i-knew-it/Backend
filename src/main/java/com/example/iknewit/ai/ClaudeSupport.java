package com.example.iknewit.ai;

import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;

/**
 * Claude 호출 구현({@link ClaudeService}, {@link ClaudeChatService})이 함께 쓰는 설정과 응답 해석.
 */
final class ClaudeSupport {

	private ClaudeSupport() {
	}

	// 모델과 최대 토큰은 요청마다 명시한다. 이 모델은 비기본 sampling 값을 받지 않으므로 temperature 등은 건드리지 않는다.
	// 판정 JSON이나 짧은 대화 응답을 바로 내면 되는 작업이라 thinking은 끈다(응답에 thinking 블록이 섞이지 않게 하고
	// 출력 토큰도 아낀다)
	static AnthropicChatOptions options(AiProperties properties) {
		return options(properties, properties.maxTokens());
	}

	// 응답 길이가 다른 작업(학습 노트처럼 긴 마크다운)은 최대 토큰을 따로 정한다. 모델은 같다
	static AnthropicChatOptions options(AiProperties properties, int maxTokens) {
		return AnthropicChatOptions.builder()
			.model(com.anthropic.models.messages.Model.of(properties.model()))
			.maxTokens(maxTokens)
			.thinkingDisabled()
			.build();
	}

	// 응답(또는 스트리밍 조각)에서 토큰 사용량을 읽는다. 정보가 없으면 null
	static TokenUsage usageOf(ChatResponse response) {
		if (response == null || response.getMetadata() == null) {
			return null;
		}
		Usage usage = response.getMetadata().getUsage();
		if (usage == null || usage.getPromptTokens() == null || usage.getCompletionTokens() == null) {
			return null;
		}
		// 응답에 사용량이 없으면 Spring AI는 null이 아니라 0/0을 돌려준다. 실제 호출은 입력 토큰이 항상 있으므로
		// 0/0은 "정보 없음"으로 보고 토큰 0짜리 로그가 남지 않게 한다
		if (usage.getPromptTokens() == 0 && usage.getCompletionTokens() == 0) {
			return null;
		}
		return new TokenUsage(usage.getPromptTokens(), usage.getCompletionTokens());
	}
}
