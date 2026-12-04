package com.example.iknewit.answer;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 피드백을 확인한 뒤 학습 완료 버튼을 누르지 않고 떠난 답변을 자동으로 완료한다(이탈 자동 완료).
 * 피드백을 처음 확인한 시각(feedback_viewed_at) 뒤 충분히(기본 30분) 지났는데 아직 완료하지 않았으면 이탈로 본다.
 * 완료는 명시적 완료와 같은 완료 로직({@link AnswerCompletionService#autoComplete})을 거치므로 스트릭 반영과 학습 노트
 * 생성이 똑같이 일어나고, 사용자가 같은 순간 직접 완료를 눌러도 사용자 행 잠금과 조건부 UPDATE 덕분에 한 번만 처리된다.
 * 대상은 조회 시점의 스냅샷이라서, 잠금을 얻은 뒤 이탈 조건을 다시 확인해 그사이 수정된 답변은 건너뛴다.
 * 피드백을 한 번도 확인하지 않은 답변은 대상이 아니다. 한 번에 처리하는 양(batch-size)을 제한해서 쌓여 있어도
 * 한 주기가 오래 걸리지 않게 한다(남은 것은 다음 주기에 처리된다).
 */
@Component
public class AbandonedLearningScheduler {

	private static final Logger log = LoggerFactory.getLogger(AbandonedLearningScheduler.class);

	private final AnswerRepository answerRepository;
	private final AnswerCompletionService completionService;
	private final Duration abandonedAfter;
	private final int batchSize;

	public AbandonedLearningScheduler(AnswerRepository answerRepository, AnswerCompletionService completionService,
		@Value("${learning.auto-complete.after}") Duration abandonedAfter,
		@Value("${learning.auto-complete.batch-size:100}") int batchSize) {
		if (abandonedAfter == null || abandonedAfter.isZero() || abandonedAfter.isNegative()) {
			throw new IllegalStateException("learning.auto-complete.after는 양수여야 합니다.");
		}
		if (batchSize <= 0) {
			throw new IllegalStateException("learning.auto-complete.batch-size는 양수여야 합니다.");
		}
		this.answerRepository = answerRepository;
		this.completionService = completionService;
		this.abandonedAfter = abandonedAfter;
		this.batchSize = batchSize;
	}

	// 주기는 설정(learning.auto-complete.check-interval, ISO-8601, 기본 PT1M)이다. 테스트 JVM은 이 값을 아주 길게 줘서
	// 주기 작업이 테스트 도중 다른 테스트의 데이터를 완료 처리하지 않게 한다
	@Scheduled(fixedDelayString = "${learning.auto-complete.check-interval:PT1M}",
		initialDelayString = "${learning.auto-complete.check-interval:PT1M}")
	public void completeAbandoned() {
		complete(Instant.now());
	}

	// 완료 처리한 답변 수를 돌려준다. 시각을 받는 이유는 테스트에서 기준 시점을 고정하기 위해서다
	public int complete(Instant now) {
		Instant cutoff = now.minus(abandonedAfter);
		List<AnswerRepository.AbandonedAnswer> abandoned = answerRepository.findAbandoned(
			FeedbackStatus.COMPLETED, AnswerStatus.COMPLETED, cutoff, PageRequest.of(0, batchSize));
		int completed = 0;
		for (AnswerRepository.AbandonedAnswer target : abandoned) {
			try {
				// 대상은 조회 시점의 스냅샷이라 사이에 답변이 수정됐을 수 있다. 잠금을 얻은 뒤 조건을 다시 확인해서
				// 이탈하지 않은 답변은 건너뛴다(건너뛰면 false)
				if (completionService.autoComplete(target.getUserId(), target.getId(), cutoff)) {
					completed++;
				}
			} catch (RuntimeException e) {
				// 한 건의 실패가 나머지를 막지 않게 한다. 답변 내용 없이 id와 오류 종류만 남긴다
				log.warn("이탈 자동 완료 실패: answerId={}, error={}", target.getId(), e.getClass().getSimpleName());
			}
		}
		if (completed > 0) {
			log.info("이탈한 답변을 자동으로 학습 완료 처리했습니다: {}건", completed);
		}
		return completed;
	}
}
