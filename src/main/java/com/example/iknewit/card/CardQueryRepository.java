package com.example.iknewit.card;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 카드 목록 조회. 순서: 다시 보기(0) → 최근 답변에 빠뜨림·오류가 있던 카드(1) → 다 맞은 카드(2) → 이해했어요(3),
 * 같은 묶음 안에서는 최근에 학습한 순(같으면 id 내림차순). 키셋 페이지네이션으로 (묶음, 학습 시각, id) 다음부터 읽는다.
 */
@Repository
public class CardQueryRepository {

	// 정렬 묶음. 조건이 바뀌면 rank(StudyCard)도 같이 바꾼다
	private static final String RANK = "(case when c.reviewStatus = :reviewAgain then 0 "
		+ "when c.reviewStatus = :understood then 3 "
		+ "when c.lastErrorAt is not null then 1 else 2 end)";

	private final EntityManager entityManager;

	public CardQueryRepository(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	public List<StudyCard> findPage(String userId, String conceptTag, Position after, int limit) {
		StringBuilder jpql = new StringBuilder("select c from StudyCard c where c.userId = :userId");
		if (conceptTag != null) {
			jpql.append(" and c.conceptTag = :conceptTag");
		}
		if (after != null) {
			jpql.append(" and (").append(RANK).append(" > :afterRank or (").append(RANK).append(" = :afterRank and ")
				.append("(c.lastStudiedAt < :afterStudiedAt or (c.lastStudiedAt = :afterStudiedAt and c.id < :afterId))))");
		}
		jpql.append(" order by ").append(RANK).append(" asc, c.lastStudiedAt desc, c.id desc");

		TypedQuery<StudyCard> query = entityManager.createQuery(jpql.toString(), StudyCard.class)
			.setParameter("userId", userId)
			// PostgreSQL enum 컬럼은 JPQL 리터럴이 아니라 파라미터로 비교한다(CLAUDE.md 개발 주의사항 10)
			.setParameter("reviewAgain", ReviewStatus.REVIEW_AGAIN)
			.setParameter("understood", ReviewStatus.UNDERSTOOD)
			.setMaxResults(limit);
		if (conceptTag != null) {
			query.setParameter("conceptTag", conceptTag);
		}
		if (after != null) {
			query.setParameter("afterRank", after.rank())
				.setParameter("afterStudiedAt", after.lastStudiedAt())
				.setParameter("afterId", after.cardId());
		}
		return query.getResultList();
	}

	/** 카드의 정렬 묶음. {@link #RANK}와 같은 규칙이다. */
	public static int rank(StudyCard card) {
		if (card.getReviewStatus() == ReviewStatus.REVIEW_AGAIN) {
			return 0;
		}
		if (card.getReviewStatus() == ReviewStatus.UNDERSTOOD) {
			return 3;
		}
		return card.getLastErrorAt() != null ? 1 : 2;
	}

	/** 커서(카드 id)가 가리키는 정렬 위치. */
	public record Position(int rank, Instant lastStudiedAt, String cardId) {
	}
}
