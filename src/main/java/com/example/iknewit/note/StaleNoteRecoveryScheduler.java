package com.example.iknewit.note;

import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 생성이 끊겨 PENDING에 갇힌 노트를 FAILED로 풀어 준다(피드백의 StaleFeedbackRecoveryScheduler와 같은 방식).
 * 노트 생성은 커밋 직후 같은 프로세스의 스레드에서 도는데, 그 사이에 서버가 재시작되면 신호가 사라져 PENDING이 영원히
 * 남고, 재생성은 FAILED만 허용해서 막힌다. 정상 생성은 AI 호출 타임아웃 안에 끝나므로 updated_at 기준 충분히
 * (기본 10분, 피드백과 같은 ai.feedback.stale-pending-timeout) 지난 PENDING은 갇힌 것으로 본다.
 * 서버가 알아서 다시 만들지는 않는다: FAILED로만 바꾸고, 재생성은 사용자가 누른다(AI 비용이 사용자 모르게 나가거나
 * 생성이 겹치는 것을 막기 위해). 재생성을 선점하면 updated_at이 갱신되어 바로 다시 FAILED가 되지 않는다.
 */
@Component
public class StaleNoteRecoveryScheduler {

	private static final Logger log = LoggerFactory.getLogger(StaleNoteRecoveryScheduler.class);

	private final LearningNoteRepository noteRepository;
	private final Duration staleTimeout;

	public StaleNoteRecoveryScheduler(LearningNoteRepository noteRepository,
		@Value("${ai.feedback.stale-pending-timeout}") Duration staleTimeout) {
		if (staleTimeout == null || staleTimeout.isZero() || staleTimeout.isNegative()) {
			throw new IllegalStateException("ai.feedback.stale-pending-timeout은 양수여야 합니다.");
		}
		this.noteRepository = noteRepository;
		this.staleTimeout = staleTimeout;
	}

	// 주기는 피드백 복구와 같은 설정(ai.feedback.stale-check-interval)이다. 테스트 JVM은 이 값을 아주 길게 줘서
	// 주기 작업이 테스트 도중 DB를 건드리지 않게 한다
	@Scheduled(fixedDelayString = "${ai.feedback.stale-check-interval:PT1M}",
		initialDelayString = "${ai.feedback.stale-check-interval:PT1M}")
	public void recoverStale() {
		recover(Instant.now());
	}

	// FAILED로 바꾼 노트 수를 돌려준다. 시각을 받는 이유는 테스트에서 기준 시점을 고정하기 위해서다
	public int recover(Instant now) {
		int recovered = noteRepository.transitionStale(NoteStatus.PENDING, NoteStatus.FAILED,
			now.minus(staleTimeout), now);
		if (recovered > 0) {
			// 노트 내용 없이 건수만 남긴다
			log.warn("생성이 끊긴 PENDING 노트를 FAILED로 되돌렸습니다: {}건", recovered);
		}
		return recovered;
	}
}
