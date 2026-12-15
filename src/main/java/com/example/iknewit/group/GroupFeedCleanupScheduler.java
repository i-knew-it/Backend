package com.example.iknewit.group;

import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 30일 지난 활동 피드를 매일 지운다(리액션은 CASCADE). 학습 기록 자체(answers 등)는 건드리지 않는다. */
@Component
public class GroupFeedCleanupScheduler {

	private static final Logger log = LoggerFactory.getLogger(GroupFeedCleanupScheduler.class);

	static final Duration RETENTION = Duration.ofDays(30);

	private final GroupFeedRepository feedRepository;

	public GroupFeedCleanupScheduler(GroupFeedRepository feedRepository) {
		this.feedRepository = feedRepository;
	}

	@Scheduled(cron = "${group.feed.cleanup-cron:0 30 4 * * *}", zone = "Asia/Seoul")
	public void scheduled() {
		try {
			log.info("30일 지난 그룹 활동 피드 {}건 정리", run(Instant.now()));
		} catch (RuntimeException e) {
			log.error("그룹 활동 피드 정리 실패: error={}", e.getClass().getSimpleName());
		}
	}

	/** 지운 수. 시각을 받는 이유는 테스트에서 기준 시점을 고정하기 위해서다. */
	public int run(Instant now) {
		return feedRepository.deleteOlderThan(now.minus(RETENTION));
	}
}
