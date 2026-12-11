package com.example.iknewit.user;

import com.example.iknewit.auth.emailcode.EmailCodeRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 매일 04:00(KST, 토큰 정리 03:00 다음) 탈퇴 유예가 끝난 계정을 완전히 지운다. 한 번에 최대 BATCH_SIZE건씩
 * MAX_BATCHES번까지 처리하고 남으면 다음 날 이어서 한다. 계정 하나가 실패해도 다른 계정은 계속 지운다.
 * 쓸모없어진 메일 확인 코드 행(만료되고 발송 윈도우도 지난 것)도 함께 정리한다.
 * 테스트 JVM은 cron을 "-"로 줘서 돌지 않게 하고, 테스트가 run()을 직접 부른다.
 */
@Component
public class AccountPurgeScheduler {

	private static final Logger log = LoggerFactory.getLogger(AccountPurgeScheduler.class);

	static final int BATCH_SIZE = 100;
	static final int MAX_BATCHES = 10;
	private static final Duration EMAIL_CODE_RETENTION = Duration.ofDays(1);

	private final AccountPurgeService purgeService;
	private final AccountDeletionPolicy deletionPolicy;
	private final EmailCodeRepository emailCodeRepository;

	public AccountPurgeScheduler(AccountPurgeService purgeService, AccountDeletionPolicy deletionPolicy,
		EmailCodeRepository emailCodeRepository) {
		this.purgeService = purgeService;
		this.deletionPolicy = deletionPolicy;
		this.emailCodeRepository = emailCodeRepository;
	}

	@Scheduled(cron = "${account.purge.cron:0 0 4 * * *}", zone = "Asia/Seoul")
	public void scheduled() {
		Instant now = Instant.now();
		int purged = run(now);
		int codes = cleanUpEmailCodes(now);
		log.info("탈퇴 유예가 끝난 계정 완전 삭제 {}건, 만료된 확인 코드 정리 {}건", purged, codes);
	}

	/** 지운 계정 수를 돌려준다. 시각을 받는 이유는 테스트에서 기준 시점을 고정하기 위해서다. */
	public int run(Instant now) {
		Instant cutoff = deletionPolicy.cutoff(now);
		int purged = 0;
		for (int batch = 0; batch < MAX_BATCHES; batch++) {
			List<String> targets = purgeService.findTargets(cutoff, BATCH_SIZE);
			if (targets.isEmpty()) {
				break;
			}
			int purgedInBatch = 0;
			for (String userId : targets) {
				try {
					if (purgeService.purge(userId, cutoff)) {
						purgedInBatch++;
					}
				} catch (RuntimeException e) {
					// 개인정보가 남지 않도록 id와 예외 종류만 기록한다. 남은 계정은 다음 실행에 다시 시도된다
					log.error("계정 완전 삭제 실패: userId={}, error={}", userId, e.getClass().getSimpleName());
				}
			}
			purged += purgedInBatch;
			// 한 건도 지우지 못한 배치(모두 실패)가 같은 목록을 계속 읽지 않게 멈춘다
			if (purgedInBatch == 0 || targets.size() < BATCH_SIZE) {
				break;
			}
		}
		return purged;
	}

	@Transactional
	public int cleanUpEmailCodes(Instant now) {
		return emailCodeRepository.deleteStale(now, now.minus(EMAIL_CODE_RETENTION));
	}
}
