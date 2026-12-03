package com.example.iknewit.answer;

import com.example.iknewit.common.BaseSoftDeleteEntity;
import com.example.iknewit.common.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "answers")
public class Answer extends BaseSoftDeleteEntity {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	// JOIN 없이 403 접근 제어를 하기 위한 직접 참조
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "user_id", nullable = false, length = 26)
	private String userId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "question_id", nullable = false, length = 26)
	private String questionId;

	@Column(nullable = false, columnDefinition = "text")
	private String content;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(nullable = false, columnDefinition = "answer_status")
	private AnswerStatus status;

	// AI 피드백 생성 상태. 변경은 AnswerRepository의 UPDATE 쿼리로 한다(분석이 별도 스레드·트랜잭션에서 끝나기 때문)
	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "feedback_status", nullable = false, columnDefinition = "feedback_status")
	private FeedbackStatus feedbackStatus;

	// FAILED가 된 원인(FAILED일 때만 값이 있다). 변경은 AnswerRepository의 UPDATE 쿼리로 한다
	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "feedback_failure_reason", columnDefinition = "feedback_failure_reason")
	private FeedbackFailureReason feedbackFailureReason;

	// AI 피드백 재시도 횟수(재시도 한도 계산용, 답변 수정은 세지 않는다). 증가는 AnswerRepository의
	// 조건부 UPDATE(claimFeedbackRetry)로만 한다
	@Column(name = "feedback_retry_count", nullable = false)
	private int feedbackRetryCount;

	// AI 피드백 분석 시도 번호(최초 0, 재시도·답변 수정마다 +1). 분석은 자기 번호가 현재 번호일 때만 결과를 기록한다
	@Column(name = "feedback_attempt", nullable = false)
	private int feedbackAttempt;

	// AI 피드백 분석을 마지막으로 요청한 시각. 제출 때 정해지고, 재시도를 선점할 때(claimFeedbackRetry) 갱신된다.
	// PENDING이 오래 이어진 답변을 찾는 기준이다(StaleFeedbackRecoveryScheduler)
	@Column(name = "feedback_requested_at", nullable = false)
	private Instant feedbackRequestedAt;

	// 피드백 최초 확인 시각 (이탈 시 자동 완료 처리 기준)
	@Column(name = "feedback_viewed_at")
	private Instant feedbackViewedAt;

	// 답변일 (사용자 타임존 기준)
	@Column(name = "answered_date", nullable = false)
	private LocalDate answeredDate;

	@Builder
	private Answer(String userId, String questionId, String content, LocalDate answeredDate) {
		this.userId = userId;
		this.questionId = questionId;
		this.content = content;
		this.answeredDate = answeredDate;
		this.status = AnswerStatus.SUBMITTED;
		this.feedbackStatus = FeedbackStatus.PENDING;
		this.feedbackRequestedAt = Instant.now();
	}
}
