package com.example.iknewit.stats;

import com.example.iknewit.answer.AnswerStatus;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 마이페이지 학습 통계 집계. 자체 테이블 없이 answers·questions·answer_feedback_items를 읽는다.
 * 삭제된 답변은 어디에도 세지 않고, 성취도는 학습을 완료한 답변의 피드백만 센다(학습 중인 답변은 수정될 수 있어서).
 */
@Repository
public class StatsQueryRepository {

	private final EntityManager entityManager;

	public StatsQueryRepository(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	/** 제출한 답변 수(학습 완료 여부와 상관없이, 삭제 제외). */
	public long countAnswers(String userId) {
		return entityManager.createQuery("select count(a) from Answer a where a.userId = :userId and a.deletedAt is null",
				Long.class)
			.setParameter("userId", userId)
			.getSingleResult();
	}

	/** 분야별 학습을 완료한 답변 수. 삭제되지 않은 답변은 사용자당 하루 1건이라 합계가 총 학습일이다. */
	public List<TagCount> countCompletedByTag(String userId) {
		return entityManager.createQuery("select new com.example.iknewit.stats.TagCount("
				+ "q.conceptTag, count(a)) from Answer a join Question q on q.id = a.questionId "
				+ "where a.userId = :userId and a.deletedAt is null and a.status = :completed "
				+ "group by q.conceptTag", TagCount.class)
			.setParameter("userId", userId)
			.setParameter("completed", AnswerStatus.COMPLETED)
			.getResultList();
	}

	/** 학습을 완료한 답변의 피드백 판정을 분야·판정별로 센다. */
	public List<JudgmentCount> countJudgmentsByTag(String userId) {
		return entityManager.createQuery("select new com.example.iknewit.stats.JudgmentCount("
				+ "q.conceptTag, i.judgment, count(i)) from AnswerFeedbackItem i join i.answer a "
				+ "join Question q on q.id = a.questionId "
				+ "where a.userId = :userId and a.deletedAt is null and a.status = :completed "
				+ "group by q.conceptTag, i.judgment", JudgmentCount.class)
			.setParameter("userId", userId)
			.setParameter("completed", AnswerStatus.COMPLETED)
			.getResultList();
	}
}
