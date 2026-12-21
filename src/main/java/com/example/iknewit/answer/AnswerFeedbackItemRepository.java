package com.example.iknewit.answer;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AnswerFeedbackItemRepository extends JpaRepository<AnswerFeedbackItem, String> {

	// 답변을 수정하면 옛 답변에 대한 피드백 항목을 모두 지운다(새 분석이 새 항목을 만든다)
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from AnswerFeedbackItem i where i.answer.id = :answerId")
	int deleteByAnswerId(@Param("answerId") String answerId);

	// ULID는 시간순이고 같은 밀리초에도 저장 순서대로 정렬되므로 id 순서가 AI가 돌려준 순서다
	List<AnswerFeedbackItem> findByAnswerIdOrderByIdAsc(String answerId);

	// 스터디 카드 목록: 여러 답변의 피드백을 한 번에 읽는다
	List<AnswerFeedbackItem> findByAnswerIdInOrderByIdAsc(Collection<String> answerIds);
}
