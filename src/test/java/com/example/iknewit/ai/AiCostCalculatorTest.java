package com.example.iknewit.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AiCostCalculatorTest {

	// claude-haiku-5-5 단가: 입력 $0.10 / 출력 $0.50 (1M 토큰당)
	private final AiCostCalculator calculator = new AiCostCalculator(
		new AiProperties("claude-haiku-5-5", 2048, new BigDecimal("0.10"), new BigDecimal("0.50")));

	@Test
	void 입력과_출력_토큰에_각각_단가를_곱해_더한다() {
		// (1000 × 0.10 + 500 × 0.50) / 1,000,000 = 0.00035
		assertThat(calculator.estimate(new TokenUsage(1000, 500))).isEqualByComparingTo("0.000350");
	}

	@Test
	void 백만_토큰이면_단가_그대로다() {
		assertThat(calculator.estimate(new TokenUsage(1_000_000, 0))).isEqualByComparingTo("0.10");
		assertThat(calculator.estimate(new TokenUsage(0, 1_000_000))).isEqualByComparingTo("0.50");
	}

	@Test
	void 토큰이_없으면_0이다() {
		assertThat(calculator.estimate(new TokenUsage(0, 0))).isEqualByComparingTo("0");
	}

	@Test
	void 소수_6자리로_반올림한다() {
		// (3 × 0.10 + 1 × 0.50) / 1,000,000 = 0.0000008
		assertThat(calculator.estimate(new TokenUsage(3, 1))).isEqualTo(new BigDecimal("0.000001"));
	}

	@Test
	void 모델을_바꾸면_설정한_단가로_계산한다() {
		AiCostCalculator other = new AiCostCalculator(
			new AiProperties("다른-모델", 2048, new BigDecimal("1.00"), new BigDecimal("5.00")));

		assertThat(other.estimate(new TokenUsage(1000, 500))).isEqualByComparingTo("0.003500");
	}
}
