package com.example.iknewit.answer;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface AnswerRepository extends JpaRepository<Answer, String> {

	Optional<Answer> findByIdAndDeletedAtIsNull(String id);

	// 오늘(사용자 타임존 기준) 이미 답변했는지. soft delete된 답변은 하루 1회 제한(부분 UNIQUE 인덱스)에서도 빠진다
	boolean existsByUserIdAndAnsweredDateAndDeletedAtIsNull(String userId, LocalDate answeredDate);

	/**
	 * 피드백 상태만 바꾼다. 비동기 분석이 자기 트랜잭션에서 호출하며, 엔티티를 읽어 덮어쓰지 않고
	 * 한 컬럼만 갱신하므로 다른 변경(학습 완료 처리 등)과 충돌하지 않는다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Answer a set a.feedbackStatus = :status where a.id = :id")
	int updateFeedbackStatus(@Param("id") String id, @Param("status") FeedbackStatus status);
}
