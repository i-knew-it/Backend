package com.example.iknewit.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 임시 구현: 아직 AI를 호출하지 않는다. 그래서 피드백 상태는 PENDING으로 남는다.
 * AI 연동을 붙일 때 이 클래스를 실제 구현으로 교체한다.
 */
@Component
class PendingFeedbackGenerator implements FeedbackGenerator {

	private static final Logger log = LoggerFactory.getLogger(PendingFeedbackGenerator.class);

	@Override
	public void generate(String answerId) {
		log.debug("AI 피드백 생성 미구현: answerId={}", answerId);
	}
}
