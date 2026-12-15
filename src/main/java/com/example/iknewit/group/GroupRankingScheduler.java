package com.example.iknewit.group;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 지난주 그룹 순위를 확정한다. 매일 01:00(한국 시간)에 돌고, 이미 확정한 주면 아무것도 하지 않는다.
 * 월요일 01:00이 첫 기회라 일요일 자정 직전에 제출한 답변을 늦게 완료해도 한 시간 여유가 있고, 월요일에 서버가 꺼져 있었어도
 * 그 주 안의 다음 실행에서 확정된다(그만큼 늦게 완료한 학습이 더 들어갈 수 있다).
 */
@Component
public class GroupRankingScheduler {

	private static final Logger log = LoggerFactory.getLogger(GroupRankingScheduler.class);

	private final GroupRankingService rankingService;

	public GroupRankingScheduler(GroupRankingService rankingService) {
		this.rankingService = rankingService;
	}

	@Scheduled(cron = "${group.ranking.finalize-cron:0 0 1 * * *}", zone = "Asia/Seoul")
	public void scheduled() {
		try {
			int saved = rankingService.finalizeLastWeek();
			if (saved > 0) {
				log.info("지난주 그룹 순위 확정: 그룹 {}개", saved);
			}
		} catch (RuntimeException e) {
			log.error("지난주 그룹 순위 확정 실패: error={}", e.getClass().getSimpleName());
		}
	}
}
