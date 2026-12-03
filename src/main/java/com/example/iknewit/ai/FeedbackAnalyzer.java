package com.example.iknewit.ai;

import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.answer.AnswerSubmitted;
import com.example.iknewit.answer.FeedbackFailureReason;
import com.example.iknewit.answer.FeedbackStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 답변 제출 뒤 AI 분석을 시작한다. 답변이 DB에 커밋된 뒤(AFTER_COMMIT), 요청과 분리된 스레드(@Async)에서 실행한다.
 * - 답변 저장 트랜잭션과 완전히 분리되어 있어, 여기서 무슨 일이 생겨도 저장된 답변은 롤백되지 않는다
 * - 분석 서비스가 처리하지 못한 예상 밖의 오류도 예외로 새어 나가지 않고 피드백 상태를 FAILED로 남긴다
 */
@Component
public class FeedbackAnalyzer {

	private static final Logger log = LoggerFactory.getLogger(FeedbackAnalyzer.class);

	private final FeedbackAnalysisService analysisService;
	private final AnswerRepository answerRepository;

	public FeedbackAnalyzer(FeedbackAnalysisService analysisService, AnswerRepository answerRepository) {
		this.analysisService = analysisService;
		this.answerRepository = answerRepository;
	}

	@Async
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onAnswerSubmitted(AnswerSubmitted event) {
		analyze(event.answerId(), event.attempt());
	}

	void analyze(String answerId, int attempt) {
		try {
			analysisService.analyze(answerId, attempt);
		} catch (RuntimeException e) {
			// 답변 원문이나 AI 응답이 로그에 남지 않도록 예외 메시지는 찍지 않고 종류만 기록
			log.error("피드백 분석 중 예상 밖의 오류: answerId={}, error={}", answerId, e.getClass().getSimpleName());
			markFailed(answerId, attempt);
		}
	}

	private void markFailed(String answerId, int attempt) {
		try {
			// 이 시도가 아직 PENDING의 주인일 때만 FAILED로 바꾼다. 다른 작업이 이미 결과를 남겼거나
			// 복구·재시도로 새 시도가 시작됐다면(0행) 덮어쓰지 않는다
			answerRepository.markFeedbackFailed(answerId, attempt, FeedbackStatus.PENDING, FeedbackStatus.FAILED,
				FeedbackFailureReason.INTERNAL_ERROR);
		} catch (RuntimeException e) {
			log.error("피드백 실패 상태 저장 실패: answerId={}, error={}", answerId, e.getClass().getSimpleName());
		}
	}
}
