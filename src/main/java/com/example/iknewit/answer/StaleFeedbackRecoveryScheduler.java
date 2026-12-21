package com.example.iknewit.answer;

import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 분석이 끊겨 PENDING에 갇힌 답변을 FAILED로 풀어 준다.
 * 분석은 커밋 직후 같은 프로세스의 스레드에서 도는데, 그 사이에 서버가 재시작되면 신호가 사라져 PENDING이 영원히 남는다
 * (프론트는 계속 폴링하고, 재시도는 FAILED만 허용해서 막힌다). 정상 분석은 AI 호출 타임아웃(30초, 재시도 1회)
 * 안에 끝나므로 분석 요청 뒤 충분히(기본 10분) 지난 PENDING은 갇힌 것으로 본다.
 * 서버가 알아서 다시 분석하지는 않는다: FAILED로만 바꾸고, 재시도는 사용자가 누른다(AI 비용이 사용자 모르게 나가거나
 * 분석이 겹치는 것을 막기 위해). 재시도를 선점하면 요청 시각이 갱신되어 바로 다시 FAILED가 되지 않는다.
 */
@Component
public class StaleFeedbackRecoveryScheduler {

	private static final Logger log = LoggerFactory.getLogger(StaleFeedbackRecoveryScheduler.class);

	private final AnswerRepository answerRepository;
	private final Duration staleTimeout;

	public StaleFeedbackRecoveryScheduler(AnswerRepository answerRepository,
		@Value("${ai.feedback.stale-pending-timeout}") Duration staleTimeout) {
		if (staleTimeout == null || staleTimeout.isZero() || staleTimeout.isNegative()) {
			throw new IllegalStateException("ai.feedback.stale-pending-timeout은 양수여야 합니다.");
		}
		this.answerRepository = answerRepository;
		this.staleTimeout = staleTimeout;
	}

	// 주기는 설정(ai.feedback.stale-check-interval, ISO-8601, 기본 PT1M)이다. 테스트 JVM은 이 값을 아주 길게 줘서
	// 주기 작업이 테스트 도중 DB를 건드리지 않게 한다(캐시되어 살아 있는 모든 컨텍스트의 스케줄러가 같은 DB를 보기 때문)
	@Scheduled(fixedDelayString = "${ai.feedback.stale-check-interval:PT1M}",
		initialDelayString = "${ai.feedback.stale-check-interval:PT1M}")
	public void recoverStale() {
		recover(Instant.now());
	}

	// FAILED로 바꾼 답변 수를 돌려준다. 시각을 받는 이유는 테스트에서 기준 시점을 고정하기 위해서다
	public int recover(Instant now) {
		int recovered = answerRepository.transitionStaleFeedbackStatus(
			FeedbackStatus.PENDING, FeedbackStatus.FAILED, FeedbackFailureReason.ANALYSIS_INTERRUPTED,
			now.minus(staleTimeout));
		if (recovered > 0) {
			// 답변 내용 없이 건수만 남긴다
			log.warn("분석이 끊긴 PENDING 답변을 FAILED로 되돌렸습니다: {}건", recovered);
		}
		return recovered;
	}
}
