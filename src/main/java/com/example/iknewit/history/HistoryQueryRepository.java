package com.example.iknewit.history;

import com.example.iknewit.answer.AnswerStatus;
import com.example.iknewit.history.dto.CalendarDay;
import com.example.iknewit.history.dto.HistoryItem;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 학습 기록 조회 전용 쿼리. 분야 필터와 커서가 있을 때만 조건을 붙이므로 JPQL을 조건에 맞게 조립한다
 * (":tag is null or ..." 형태는 PostgreSQL이 null 파라미터의 타입을 정하지 못해 실패할 수 있어서 쓰지 않는다).
 */
@Repository
public class HistoryQueryRepository {

	private final EntityManager entityManager;

	public HistoryQueryRepository(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	/**
	 * from~to(양끝 포함) 중 학습을 완료한 날과 그날의 답변 id. 삭제되지 않은 답변은 사용자당 하루 1건
	 * (부분 유니크 인덱스 uq_answers_user_date_active)이라 날짜가 겹치지 않는다.
	 */
	public List<CalendarDay> findCompletedDays(String userId, LocalDate from, LocalDate to) {
		return entityManager.createQuery("select new com.example.iknewit.history.dto.CalendarDay("
				+ "a.answeredDate, a.id) from Answer a "
				+ "where a.userId = :userId and a.deletedAt is null and a.status = :completed "
				+ "and a.answeredDate between :from and :to order by a.answeredDate asc", CalendarDay.class)
			.setParameter("userId", userId)
			.setParameter("completed", AnswerStatus.COMPLETED)
			.setParameter("from", from)
			.setParameter("to", to)
			.getResultList();
	}

	/**
	 * 삭제되지 않은 내 답변을 최신순(답변일 내림차순, 같은 날이면 id 내림차순)으로 최대 limit건 읽는다.
	 * after가 있으면 그 위치(답변일, id) 다음부터다(키셋 페이지네이션: 중간에 행이 추가·삭제돼도 중복·누락이 없다).
	 */
	public List<HistoryItem> findPage(String userId, String conceptTag, Position after, int limit) {
		StringBuilder jpql = new StringBuilder("select new com.example.iknewit.history.dto.HistoryItem("
			+ "a.id, a.answeredDate, q.content, q.conceptTag, q.difficulty, a.feedbackStatus, "
			+ "case when a.status = :completed then true else false end, n.status) "
			+ "from Answer a join Question q on q.id = a.questionId "
			+ "left join LearningNote n on n.answerId = a.id "
			+ "where a.userId = :userId and a.deletedAt is null");
		if (conceptTag != null) {
			jpql.append(" and q.conceptTag = :conceptTag");
		}
		if (after != null) {
			jpql.append(" and (a.answeredDate < :afterDate or (a.answeredDate = :afterDate and a.id < :afterId))");
		}
		jpql.append(" order by a.answeredDate desc, a.id desc");

		TypedQuery<HistoryItem> query = entityManager.createQuery(jpql.toString(), HistoryItem.class)
			.setParameter("userId", userId)
			.setParameter("completed", AnswerStatus.COMPLETED)
			.setMaxResults(limit);
		if (conceptTag != null) {
			query.setParameter("conceptTag", conceptTag);
		}
		if (after != null) {
			query.setParameter("afterDate", after.answeredDate()).setParameter("afterId", after.answerId());
		}
		return query.getResultList();
	}

	/** 커서가 가리키는 위치. 커서(답변 id)의 답변일을 함께 써야 같은 정렬 기준으로 이어 읽을 수 있다. */
	public record Position(LocalDate answeredDate, String answerId) {
	}
}
