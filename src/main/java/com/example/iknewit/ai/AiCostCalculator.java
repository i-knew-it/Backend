package com.example.iknewit.ai;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * 토큰 사용량으로 추정 비용(USD)을 계산한다. 단가는 설정(ai.feedback)에서 읽는다.
 * 비용 = 입력 토큰 × 입력 단가 + 출력 토큰 × 출력 단가 (단가는 1M 토큰당)
 */
@Component
public class AiCostCalculator {

	private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
	// ai_usage_logs.estimated_cost_usd는 소수 6자리
	private static final int SCALE = 6;

	private final AiProperties properties;

	public AiCostCalculator(AiProperties properties) {
		this.properties = properties;
	}

	public BigDecimal estimate(TokenUsage usage) {
		BigDecimal input = properties.inputPricePerMillionTokens()
			.multiply(BigDecimal.valueOf(usage.promptTokens()));
		BigDecimal output = properties.outputPricePerMillionTokens()
			.multiply(BigDecimal.valueOf(usage.completionTokens()));
		return input.add(output).divide(MILLION, SCALE, RoundingMode.HALF_UP);
	}
}
