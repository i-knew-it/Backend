package com.example.iknewit.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.ai.TokenUsage;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자유 채팅의 사용량 로그가 실제 DB에 answer_id 없이 CHAT으로 저장되는지 검증한다. 다른 자유 채팅 테스트는 사용량 저장소를
 * 가짜로 바꿔서 이 매핑(ai_feature enum, null answer_id)을 보지 못하므로 따로 둔다.
 * 롤백되는 트랜잭션이라 DB에 아무것도 남지 않고, 같은 DB의 다른 요청이 남긴 로그와 섞이지 않도록 이 테스트만의 고유한
 * 토큰 수로 행을 찾는다. 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
@Transactional
class FreeChatUsageLogPersistenceTest {

	@Autowired
	FreeChatService freeChatService;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@PersistenceContext
	EntityManager entityManager;

	@Test
	void 자유_채팅_사용량은_answer_id_없이_CHAT으로_저장되고_비용이_계산된다() {
		// 다른 요청의 로그와 겹치지 않는 값(실제 호출에서는 나오지 않는 큰 토큰 수)
		int promptTokens = 700_000 + ThreadLocalRandom.current().nextInt(100_000);

		freeChatService.recordUsage(new TokenUsage(promptTokens, 12));
		entityManager.flush();

		List<Map<String, Object>> rows = jdbcTemplate.queryForList("select feature::text as feature, answer_id, completion_tokens, "
			+ "estimated_cost_usd from ai_usage_logs where prompt_tokens = ? and completion_tokens = 12", promptTokens);
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0)).containsEntry("feature", "CHAT").containsEntry("answer_id", null);
		// 설정 단가(입력 0.10, 출력 0.50 / 1M 토큰): (promptTokens × 0.10 + 12 × 0.50) / 1M
		BigDecimal expected = BigDecimal.valueOf(promptTokens).multiply(new BigDecimal("0.10"))
			.add(new BigDecimal("12").multiply(new BigDecimal("0.50")))
			.divide(BigDecimal.valueOf(1_000_000), 6, java.math.RoundingMode.HALF_UP);
		assertThat((BigDecimal) rows.get(0).get("estimated_cost_usd")).isEqualByComparingTo(expected);
	}

	@Test
	void 사용량_정보가_없으면_로그를_남기지_않는다() {
		long before = jdbcTemplate.queryForObject("select count(*) from ai_usage_logs where prompt_tokens = 424242 and completion_tokens = 4242",
			Long.class);

		freeChatService.recordUsage(null);
		entityManager.flush();

		assertThat(jdbcTemplate.queryForObject("select count(*) from ai_usage_logs where prompt_tokens = 424242 and completion_tokens = 4242",
			Long.class)).isEqualTo(before);
	}
}
