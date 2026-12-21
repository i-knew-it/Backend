package com.example.iknewit.card;

import com.example.iknewit.common.BaseTimeEntity;
import com.example.iknewit.common.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

/**
 * 스터디 카드. 학습을 완료한 오늘의 질문은 맞든 틀리든 카드가 되고, 사용자 + 질문당 1장이다.
 * 앞면·뒷면 문구는 저장하지 않고 질문·채점 기준·answerId 답변의 피드백으로 조회할 때 조합한다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
// 바뀐 컬럼만 UPDATE한다: 상태 변경과 재학습이 서로 다른 컬럼을 고칠 때 읽어 둔 옛 값으로 덮어쓰지 않게(PR #83 리뷰)
@DynamicUpdate
@Table(name = "study_cards",
	uniqueConstraints = @UniqueConstraint(name = "uq_study_cards_user_question", columnNames = {"user_id", "question_id"}))
public class StudyCard extends BaseTimeEntity {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "user_id", nullable = false, length = 26)
	private String userId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "question_id", nullable = false, length = 26)
	private String questionId;

	// 가장 최근에 학습을 완료한 답변
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "answer_id", nullable = false, length = 26)
	private String answerId;

	// 질문의 분야 태그 (필터용)
	@Column(name = "concept_tag", nullable = false, length = 50)
	private String conceptTag;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(name = "review_status", nullable = false, columnDefinition = "review_status")
	private ReviewStatus reviewStatus;

	@Column(name = "last_studied_at", nullable = false)
	private Instant lastStudiedAt;

	// 최근 답변에 빠뜨림·오류가 있었으면 그 학습 완료 시각, 다 맞았으면 null
	@Column(name = "last_error_at")
	private Instant lastErrorAt;

	@Builder
	private StudyCard(String userId, String questionId, String answerId, String conceptTag, Instant studiedAt,
		boolean hasMistakes) {
		this.userId = userId;
		this.questionId = questionId;
		this.answerId = answerId;
		this.conceptTag = conceptTag;
		this.reviewStatus = ReviewStatus.DEFAULT;
		this.lastStudiedAt = studiedAt;
		this.lastErrorAt = hasMistakes ? studiedAt : null;
	}

	/**
	 * 같은 질문을 다시 학습 완료했을 때 최신 답변으로 갱신한다. 이번에 빠뜨림·오류가 있으면 "이해했어요"였던 카드도
	 * 기본 상태로 되돌린다("다시 보기"는 사용자가 고른 것이라 그대로 둔다).
	 */
	public void relearn(String answerId, Instant studiedAt, boolean hasMistakes) {
		this.answerId = answerId;
		this.lastStudiedAt = studiedAt;
		this.lastErrorAt = hasMistakes ? studiedAt : null;
		if (hasMistakes && reviewStatus == ReviewStatus.UNDERSTOOD) {
			this.reviewStatus = ReviewStatus.DEFAULT;
		}
	}

	public void changeStatus(ReviewStatus status) {
		this.reviewStatus = status;
	}
}
