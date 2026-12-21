package com.example.iknewit.ai;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerFeedbackItem;
import com.example.iknewit.answer.AnswerFeedbackItemRepository;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.answer.FeedbackFailureReason;
import com.example.iknewit.answer.FeedbackStatus;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 저장된 답변 1건의 AI 피드백을 만든다.
 * - AI 호출은 DB 트랜잭션(커넥션) 밖에서 한다. 호출이 느려도 DB 연결을 붙잡지 않는다
 * - 결과 저장(피드백 항목, 사용량 로그, 상태 변경)은 한 트랜잭션이라 "항목은 없는데 COMPLETED" 같은 상태가 생기지 않는다
 * - 호출·응답 형식 오류는 FAILED로 남기고 답변은 그대로 둔다. 응답을 못 쓰더라도 토큰을 썼다면 사용량은 기록한다
 * 비동기 실행은 이 클래스가 아니라 호출하는 {@link FeedbackAnalyzer}(커밋 후 @Async 리스너)가 맡는다.
 */
@Service
public class FeedbackAnalysisService {

	private static final Logger log = LoggerFactory.getLogger(FeedbackAnalysisService.class);

	private final AnswerRepository answerRepository;
	private final QuestionRepository questionRepository;
	private final AnswerFeedbackItemRepository feedbackItemRepository;
	private final AiUsageLogRepository usageLogRepository;
	private final AiFeedbackService aiFeedbackService;
	private final AiCostCalculator costCalculator;
	private final TransactionTemplate transactionTemplate;

	public FeedbackAnalysisService(AnswerRepository answerRepository, QuestionRepository questionRepository,
		AnswerFeedbackItemRepository feedbackItemRepository, AiUsageLogRepository usageLogRepository,
		AiFeedbackService aiFeedbackService, AiCostCalculator costCalculator,
		PlatformTransactionManager transactionManager) {
		this.answerRepository = answerRepository;
		this.questionRepository = questionRepository;
		this.feedbackItemRepository = feedbackItemRepository;
		this.usageLogRepository = usageLogRepository;
		this.aiFeedbackService = aiFeedbackService;
		this.costCalculator = costCalculator;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
	}

	/**
	 * @param attempt 이 분석 요청의 시도 번호(최초 0, 재시도·답변 수정마다 1씩 증가). 이 번호가 DB의 현재 번호와 다르면
	 *                복구와 재시도·수정으로 이미 밀려난 오래된 요청이므로, AI를 호출하지 않고 결과도 기록하지 않는다
	 */
	public void analyze(String answerId, int attempt) {
		Optional<Answer> found = answerRepository.findByIdAndDeletedAtIsNull(answerId);
		if (found.isEmpty()) {
			log.warn("피드백 분석 대상 답변이 없습니다: answerId={}", answerId);
			return;
		}
		Answer answer = found.get();
		// 이미 처리된 답변(COMPLETED·FAILED)을 다시 분석하지 않는다
		if (answer.getFeedbackStatus() != FeedbackStatus.PENDING) {
			return;
		}
		// 대기열에서 오래 기다리는 사이 복구 → 재시도로 새 시도가 시작됐다면 이 요청은 밀려난 것이다(AI 비용도 아낀다)
		if (answer.getFeedbackAttempt() != attempt) {
			log.warn("밀려난 분석 요청을 건너뜁니다: answerId={}, 요청 시도={}, 현재 시도={}",
				answerId, attempt, answer.getFeedbackAttempt());
			return;
		}
		Optional<Question> question = questionRepository.findById(answer.getQuestionId());
		if (question.isEmpty()) {
			log.error("피드백 분석에 쓸 질문이 없습니다: answerId={}", answerId);
			recordFailure(answerId, attempt, null, FeedbackFailureReason.INTERNAL_ERROR);
			return;
		}

		FeedbackResult result;
		try {
			result = aiFeedbackService.analyze(question.get().getContent(),
				question.get().getEvaluationCriteria(), answer.getContent());
		} catch (AiFeedbackException e) {
			// 답변 원문·AI 응답·키가 로그에 남지 않도록 고정 문구와 원인 예외의 클래스 이름만 기록한다
			// (예: 인증 오류, 모델 없음, 시간 초과를 클래스 이름으로 구분할 수 있다)
			log.warn("AI 피드백 생성 실패: answerId={}, reason={}, cause={}", answerId, e.getMessage(), causeChain(e));
			// 사용량이 있으면 호출은 됐는데 응답을 쓸 수 없는 것(형식 오류 등), 없으면 호출 자체가 실패한 것이다
			recordFailure(answerId, attempt, e.getUsage(),
				e.getUsage() != null ? FeedbackFailureReason.AI_RESPONSE_INVALID : FeedbackFailureReason.AI_UNAVAILABLE);
			return;
		}
		recordSuccess(answerId, attempt, result);
	}

	// 원인 예외를 클래스 이름으로만 이어 붙인다 (메시지는 요청·응답 내용을 담을 수 있어 쓰지 않는다). 순환 방지를 위해 최대 5단계
	public static String causeChain(Throwable error) {
		StringBuilder chain = new StringBuilder();
		Throwable current = error.getCause();
		for (int depth = 0; current != null && depth < 5; depth++) {
			chain.append(chain.isEmpty() ? "" : " <- ").append(current.getClass().getSimpleName());
			current = current.getCause();
		}
		return chain.isEmpty() ? "없음" : chain.toString();
	}

	/**
	 * 피드백 항목 + 사용량 로그 + COMPLETED를 한 트랜잭션으로. 항목은 AI가 돌려준 순서대로 저장한다.
	 * 상태를 PENDING → COMPLETED로 바꾸는 조건부 UPDATE를 먼저 해서 "이 시도가 아직 이 답변의 주인인지"를 가린다.
	 * 이미 다른 작업이 결과를 남겼거나 복구·재시도로 새 시도가 시작됐다면(0행) 내 항목은 버리고,
	 * AI를 호출해 토큰은 썼으므로 사용량만 기록한다. UPDATE가 행을 잠그기 때문에 겹친 작업이 둘 다 항목을 저장하는 일은 없다.
	 */
	private void recordSuccess(String answerId, int attempt, FeedbackResult result) {
		transactionTemplate.executeWithoutResult(status -> {
			int claimed = answerRepository.transitionFeedbackStatus(answerId, attempt,
				FeedbackStatus.PENDING, FeedbackStatus.COMPLETED);
			if (claimed == 1) {
				Answer answerRef = answerRepository.getReferenceById(answerId);
				for (FeedbackItem item : result.items()) {
					feedbackItemRepository.save(AnswerFeedbackItem.builder()
						.answer(answerRef)
						.judgment(item.judgment())
						.targetText(item.targetText())
						.reason(item.reason())
						.build());
				}
			} else {
				log.warn("피드백 결과를 버렸습니다(이미 다른 작업이 처리했거나 새 시도로 밀려남): answerId={}, 시도={}", answerId, attempt);
			}
			saveUsage(answerId, result.usage());
		});
	}

	// 실패해도 토큰을 썼다면(응답 형식 오류 등) 사용량은 남긴다. 호출 자체가 실패했으면 usage가 null이라 남기지 않는다.
	// 상태는 이 시도가 아직 PENDING의 주인일 때만 FAILED로 바꾼다(다른 작업이 남긴 결과나 새 시도의 PENDING을 덮어쓰지 않는다)
	// 실패 원인(reason)도 함께 남겨 조회 응답이 원인에 맞는 안내 문구를 내려줄 수 있게 한다
	private void recordFailure(String answerId, int attempt, TokenUsage usage, FeedbackFailureReason reason) {
		transactionTemplate.executeWithoutResult(status -> {
			saveUsage(answerId, usage);
			answerRepository.markFeedbackFailed(answerId, attempt, FeedbackStatus.PENDING, FeedbackStatus.FAILED, reason);
		});
	}

	private void saveUsage(String answerId, TokenUsage usage) {
		if (usage == null) {
			return;
		}
		usageLogRepository.save(AiUsageLog.builder()
			.answerId(answerId)
			.feature(AiFeature.FEEDBACK)
			.promptTokens(usage.promptTokens())
			.completionTokens(usage.completionTokens())
			.estimatedCostUsd(costCalculator.estimate(usage))
			.build());
	}
}
