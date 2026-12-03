package com.example.iknewit.answer;

import com.example.iknewit.answer.dto.FeedbackResponse;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.UserRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 피드백 조회와 재시도. 둘 다 본인 답변만 대상이다.
 */
@Service
public class AnswerFeedbackService {

	// 답변당 재시도 한도. 재시도 1회마다 AI 호출 비용이 든다
	static final int MAX_RETRIES = 3;

	private final UserRepository userRepository;
	private final AnswerRepository answerRepository;
	private final AnswerFeedbackItemRepository feedbackItemRepository;
	private final ApplicationEventPublisher eventPublisher;

	public AnswerFeedbackService(UserRepository userRepository, AnswerRepository answerRepository,
		AnswerFeedbackItemRepository feedbackItemRepository, ApplicationEventPublisher eventPublisher) {
		this.userRepository = userRepository;
		this.answerRepository = answerRepository;
		this.feedbackItemRepository = feedbackItemRepository;
		this.eventPublisher = eventPublisher;
	}

	/**
	 * 피드백 조회. items는 COMPLETED일 때만 채운다(PENDING·FAILED에는 아직/끝내 없다).
	 * 처음 COMPLETED를 확인한 시각만 기록한다(이탈 시 자동 완료 처리의 기준). 학습 상태(status)는 바꾸지 않는다.
	 */
	@Transactional
	public FeedbackResponse getFeedback(String userId, String answerId) {
		requireActiveUser(userId);
		Answer answer = findOwned(userId, answerId);
		List<FeedbackResponse.Item> items = List.of();
		if (answer.getFeedbackStatus() == FeedbackStatus.COMPLETED) {
			items = feedbackItemRepository.findByAnswerIdOrderByIdAsc(answerId).stream()
				.map(item -> new FeedbackResponse.Item(item.getId(), item.getJudgment(), item.getTargetText(),
					item.getReason()))
				.toList();
		}
		FeedbackResponse response = toResponse(answer, items);
		if (answer.getFeedbackStatus() == FeedbackStatus.COMPLETED) {
			// 이미 기록된 시각은 덮어쓰지 않는다(조건부 UPDATE)
			answerRepository.markFeedbackViewed(answerId, Instant.now());
		}
		return response;
	}

	/**
	 * 피드백 재시도: FAILED이고 횟수가 남았을 때만 PENDING으로 되돌리고 분석을 다시 시작한다.
	 * 선점은 한 번의 조건부 UPDATE라서 동시에 여러 번 눌러도 한 요청만 시작된다.
	 */
	@Transactional
	public FeedbackResponse retry(String userId, String answerId) {
		requireActiveUser(userId);
		findOwned(userId, answerId);
		int claimed = answerRepository.claimFeedbackRetry(answerId, userId,
			FeedbackStatus.FAILED, FeedbackStatus.PENDING, MAX_RETRIES, Instant.now());
		// 선점 UPDATE가 영속성 컨텍스트를 비우므로 아래 조회는 DB의 최신 값이다
		Answer current = findOwned(userId, answerId);
		if (claimed == 0) {
			// 선점하지 못한 이유를 구분한다: FAILED가 아니면(처리 중·이미 완료·다른 요청이 먼저 선점) NOT_RETRYABLE,
			// FAILED인데 못 했다면 횟수를 다 쓴 것이다
			if (current.getFeedbackStatus() != FeedbackStatus.FAILED) {
				throw new ApiException(ErrorCode.FEEDBACK_NOT_RETRYABLE);
			}
			throw new ApiException(ErrorCode.FEEDBACK_RETRY_LIMIT_EXCEEDED);
		}
		// 리스너가 AFTER_COMMIT에 실행되므로 PENDING 전환이 커밋된 뒤에만 분석이 시작된다
		// 시도 번호는 선점으로 올라간 번호다. 이 번호로 시작한 분석만 이 답변의 결과를 기록할 수 있다
		eventPublisher.publishEvent(new AnswerSubmitted(answerId, current.getFeedbackAttempt()));
		return toResponse(current, List.of());
	}

	// Access Token은 DB를 확인하지 않으므로, 토큰이 유효해도 그 사이 탈퇴(soft delete)한 계정일 수 있다.
	// 이 경우 인증이 유효하지 않은 것으로 보고 401을 준다(답변 제출·오늘의 질문·내 정보 조회와 같은 처리)
	private void requireActiveUser(String userId) {
		if (!userRepository.existsByIdAndDeletedAtIsNull(userId)) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
	}

	// 없는 답변·삭제된 답변·남의 답변은 모두 같은 403이다(답변 존재 여부를 알려주지 않기 위해)
	private Answer findOwned(String userId, String answerId) {
		return answerRepository.findByIdAndDeletedAtIsNull(answerId)
			.filter(answer -> answer.getUserId().equals(userId))
			.orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
	}

	// 답변 수정(AnswerService)도 같은 응답을 쓴다
	static FeedbackResponse toResponse(Answer answer, List<FeedbackResponse.Item> items) {
		int remaining = Math.max(0, MAX_RETRIES - answer.getFeedbackRetryCount());
		// 실패 원인은 FAILED일 때만 내려간다(재시도·수정으로 PENDING이 되면 DB에서도 비워진다)
		boolean failed = answer.getFeedbackStatus() == FeedbackStatus.FAILED;
		FeedbackFailureReason reason = failed ? answer.getFeedbackFailureReason() : null;
		String errorMessage = !failed ? null
			: reason != null ? reason.getMessage() : FeedbackFailureReason.FALLBACK_MESSAGE;
		return new FeedbackResponse(answer.getId(), answer.getFeedbackStatus(), answer.getContent(), remaining,
			answer.getStatus() == AnswerStatus.COMPLETED, reason, errorMessage, items);
	}
}
