package com.example.iknewit.question;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyQuestionAssignmentRepository extends JpaRepository<DailyQuestionAssignment, String> {

	Optional<DailyQuestionAssignment> findByUserIdAndAssignedDate(String userId, LocalDate assignedDate);

	// 이 질문이 이 사용자에게 그 날짜로 배정된 것인지 (답변 제출 시 questionId 검증)
	boolean existsByUserIdAndQuestionIdAndAssignedDate(String userId, String questionId, LocalDate assignedDate);

	// since(포함) 이후에 출제된 질문 ID
	@Query("select a.questionId from DailyQuestionAssignment a where a.userId = :userId and a.assignedDate >= :since")
	Set<String> findQuestionIdsAssignedSince(@Param("userId") String userId, @Param("since") LocalDate since);

	@Query("select new com.example.iknewit.question.LastAssignedQuestion(a.questionId, max(a.assignedDate)) "
		+ "from DailyQuestionAssignment a where a.userId = :userId and a.questionId in :questionIds "
		+ "group by a.questionId")
	List<LastAssignedQuestion> findLastAssignedDates(@Param("userId") String userId,
		@Param("questionIds") Collection<String> questionIds);

	/**
	 * 오늘 배정이 없을 때만 넣는다. UNIQUE(user_id, assigned_date) 충돌은 예외가 아니라 "넣지 않음"(0)으로 끝난다.
	 * 예외로 처리하면 PostgreSQL에서 실패한 INSERT가 트랜잭션을 중단시켜 이후 조회를 할 수 없다.
	 * 동시에 두 요청이 오면 먼저 커밋한 쪽이 이기고, 나머지는 그 배정을 다시 조회해서 같은 질문을 돌려준다.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = "insert into daily_question_assignments (id, user_id, question_id, assigned_date, created_at) "
		+ "values (:id, :userId, :questionId, :assignedDate, now()) "
		+ "on conflict (user_id, assigned_date) do nothing", nativeQuery = true)
	int insertIfAbsent(@Param("id") String id, @Param("userId") String userId,
		@Param("questionId") String questionId, @Param("assignedDate") LocalDate assignedDate);
}
