package com.example.iknewit.answer;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface AnswerRepository extends JpaRepository<Answer, String> {

	Optional<Answer> findByIdAndDeletedAtIsNull(String id);

	/**
	 * 답변 행을 잠그고(SELECT ... FOR UPDATE) 조회한다. 같은 답변에 대한 꼬리 질문 저장을 한 번에 하나씩 처리해서,
	 * "마지막 메시지가 내가 읽은 그대로인지" 확인한 뒤 저장하는 사이에 다른 요청이 끼어들지 못하게 하는 용도다.
	 * 트랜잭션 안에서 호출해야 하고, 트랜잭션이 끝날 때 잠금이 풀린다.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Answer a where a.id = :id and a.deletedAt is null")
	Optional<Answer> findByIdForUpdate(@Param("id") String id);

	// 오늘(사용자 타임존 기준) 이미 답변했는지. soft delete된 답변은 하루 1회 제한(부분 UNIQUE 인덱스)에서도 빠진다
	boolean existsByUserIdAndAnsweredDateAndDeletedAtIsNull(String userId, LocalDate answeredDate);

	// 오늘의 답변 (삭제되지 않은 것). 하루 1건 제한이라 최대 1건이다
	Optional<Answer> findByUserIdAndAnsweredDateAndDeletedAtIsNull(String userId, LocalDate answeredDate);

	/**
	 * 피드백 상태를 from일 때만, 그리고 이 분석의 시도 번호(attempt)가 아직 현재 번호일 때만 to로 바꾼다.
	 * 바뀐 행 수(1 또는 0)로 "이 분석이 아직 이 답변의 주인인지"를 알 수 있다.
	 * 조건 없이 덮어쓰면 오래된 작업이 다른 작업이 이미 남긴 결과(COMPLETED/FAILED)를 되돌릴 수 있고, 상태만 확인하면
	 * 복구 → 재시도로 새 시도(같은 PENDING)가 시작된 뒤에 늦게 끝난 이전 시도가 새 시도의 상태를 바꿔 버린다.
	 * 시도 번호(feedback_attempt)는 재시도를 선점할 때와 답변을 수정할 때 올라가므로 시도마다 다르다. 엔티티를 읽어 덮어쓰지 않고
	 * 한 컬럼만 갱신하므로 다른 변경(학습 완료 처리 등)과도 충돌하지 않는다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Answer a set a.feedbackStatus = :to "
		+ "where a.id = :id and a.feedbackAttempt = :attempt and a.feedbackStatus = :from")
	int transitionFeedbackStatus(@Param("id") String id, @Param("attempt") int attempt,
		@Param("from") FeedbackStatus from, @Param("to") FeedbackStatus to);

	/**
	 * 이 분석 시도가 아직 PENDING의 주인일 때만 FAILED로 바꾸고 실패 원인을 남긴다(transitionFeedbackStatus와 같은 조건).
	 * 바뀐 행 수(1 또는 0)를 돌려준다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Answer a set a.feedbackStatus = :failed, a.feedbackFailureReason = :reason "
		+ "where a.id = :id and a.feedbackAttempt = :attempt and a.feedbackStatus = :pending")
	int markFeedbackFailed(@Param("id") String id, @Param("attempt") int attempt,
		@Param("pending") FeedbackStatus pending, @Param("failed") FeedbackStatus failed,
		@Param("reason") FeedbackFailureReason reason);

	/**
	 * 재시도를 선점한다: 내 삭제되지 않은 답변이 from(FAILED)이고 재시도 횟수가 한도 미만일 때만
	 * to(PENDING)로 되돌리고 횟수를 1 올린다(실패 원인은 비운다). 한 번의 UPDATE라 더블클릭·동시 요청에도 한 요청만 1을 돌려받는다.
	 * enum 값은 리터럴이 아니라 파라미터로 넘긴다(PostgreSQL enum 컬럼에 문자열 리터럴을 쓰면 타입이 맞지 않는다).
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Answer a set a.feedbackStatus = :to, a.feedbackRetryCount = a.feedbackRetryCount + 1, "
		+ "a.feedbackFailureReason = null, a.feedbackAttempt = a.feedbackAttempt + 1, a.feedbackRequestedAt = :now "
		+ "where a.id = :id and a.userId = :userId and a.deletedAt is null "
		+ "and a.feedbackStatus = :from and a.feedbackRetryCount < :maxRetries")
	int claimFeedbackRetry(@Param("id") String id, @Param("userId") String userId,
		@Param("from") FeedbackStatus from, @Param("to") FeedbackStatus to, @Param("maxRetries") int maxRetries,
		@Param("now") Instant now);

	/**
	 * 답변 내용을 새 내용으로 바꾸고 피드백을 처음부터 다시 시작한다: 상태를 to(PENDING)로, 시도 번호를 +1(옛 내용으로
	 * 돌던 분석이 늦게 끝나도 결과를 기록하지 못하게), 분석 요청 시각을 now로, 피드백 확인 시각을 비운다.
	 * 재시도 횟수는 건드리지 않는다. 학습을 이미 완료한 답변(completed)은 바꾸지 않고 0을 돌려준다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Answer a set a.content = :content, a.feedbackStatus = :to, a.feedbackFailureReason = null, "
		+ "a.feedbackAttempt = a.feedbackAttempt + 1, "
		+ "a.feedbackRequestedAt = :now, a.feedbackViewedAt = null, a.updatedAt = :now "
		+ "where a.id = :id and a.userId = :userId and a.deletedAt is null and a.status <> :completed")
	int reviseContent(@Param("id") String id, @Param("userId") String userId, @Param("content") String content,
		@Param("to") FeedbackStatus to, @Param("completed") AnswerStatus completed, @Param("now") Instant now);

	/**
	 * 분석 요청 시각이 cutoff보다 오래된 from(PENDING) 답변을 to(FAILED)로 바꾸고 실패 원인(reason)을 남긴다.
	 * 서버 재시작 등으로 분석이 끊겨 PENDING에 갇힌 답변을 사용자가 재시도할 수 있는 상태로 풀어 주는 용도다.
	 * 조건부 UPDATE라 그사이 분석이 정상적으로 끝난 답변(COMPLETED/FAILED)은 건드리지 않고, 바꾼 행 수를 돌려준다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Answer a set a.feedbackStatus = :to, a.feedbackFailureReason = :reason "
		+ "where a.feedbackStatus = :from and a.feedbackRequestedAt < :cutoff and a.deletedAt is null")
	int transitionStaleFeedbackStatus(@Param("from") FeedbackStatus from, @Param("to") FeedbackStatus to,
		@Param("reason") FeedbackFailureReason reason, @Param("cutoff") Instant cutoff);

	/**
	 * 피드백을 처음 확인한 시각을 기록한다. 이미 있으면 덮어쓰지 않는다(이탈 시 자동 완료 처리의 기준 시각).
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Answer a set a.feedbackViewedAt = :now where a.id = :id and a.feedbackViewedAt is null")
	int markFeedbackViewed(@Param("id") String id, @Param("now") Instant now);

	/** 이탈 자동 완료 대상 한 건: 답변 id와 주인(완료 처리에 사용자 행 잠금이 필요하다). */
	interface AbandonedAnswer {

		String getId();

		String getUserId();
	}

	/**
	 * 피드백을 처음 확인한 시각(feedback_viewed_at)이 cutoff보다 오래됐는데 학습을 완료하지 않은 답변을 오래된 순서로 찾는다.
	 * 피드백을 한 번도 보지 않은 답변(확인 시각 없음)과 삭제된 답변, 탈퇴한 사용자의 답변은 제외한다
	 * (탈퇴한 사용자는 완료 처리가 계속 거절되어 매번 다시 잡히기 때문이다).
	 */
	@Query("select a.id as id, a.userId as userId from Answer a "
		+ "where a.deletedAt is null and a.feedbackStatus = :feedbackStatus and a.status <> :completed "
		+ "and a.feedbackViewedAt is not null and a.feedbackViewedAt < :cutoff "
		+ "and exists (select 1 from User u where u.id = a.userId and u.deletedAt is null) "
		+ "order by a.feedbackViewedAt asc")
	List<AbandonedAnswer> findAbandoned(@Param("feedbackStatus") FeedbackStatus feedbackStatus,
		@Param("completed") AnswerStatus completed, @Param("cutoff") Instant cutoff, Pageable pageable);

	/**
	 * 학습 상태(status)를 from일 때만 to로 바꾼다. 바뀐 행 수(1 또는 0)로 "내가 바꿨는지"를 알 수 있어서,
	 * 학습 완료(스트릭 반영)가 같은 답변에 두 번 일어나지 않게 하는 용도다. 피드백 상태(feedback_status)와는 별개다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Answer a set a.status = :to where a.id = :id and a.status = :from")
	int transitionLearningStatus(@Param("id") String id, @Param("from") AnswerStatus from,
		@Param("to") AnswerStatus to);
}
