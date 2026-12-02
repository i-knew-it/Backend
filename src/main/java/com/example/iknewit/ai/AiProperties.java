package com.example.iknewit.ai;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 피드백 분석용 AI 설정. 모델 ID와 단가를 한곳(application.yaml의 ai.feedback)에 모아서,
 * 모델을 바꿀 때 단가가 어긋난 채 비용이 기록되는 일이 없게 한다.
 */
@ConfigurationProperties(prefix = "ai.feedback")
public record AiProperties(
	String model,
	int maxTokens,
	// USD / 1M 토큰
	BigDecimal inputPricePerMillionTokens,
	BigDecimal outputPricePerMillionTokens
) {

	public AiProperties {
		if (model == null || model.isBlank()) {
			throw new IllegalArgumentException("ai.feedback.model이 필요합니다.");
		}
		if (maxTokens <= 0) {
			throw new IllegalArgumentException("ai.feedback.max-tokens는 양수여야 합니다.");
		}
		if (inputPricePerMillionTokens == null || outputPricePerMillionTokens == null
			|| inputPricePerMillionTokens.signum() < 0 || outputPricePerMillionTokens.signum() < 0) {
			throw new IllegalArgumentException("ai.feedback의 모델 단가가 필요합니다.");
		}
	}
}
