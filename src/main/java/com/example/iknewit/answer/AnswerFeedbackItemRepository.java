package com.example.iknewit.answer;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnswerFeedbackItemRepository extends JpaRepository<AnswerFeedbackItem, String> {

	// ULID는 시간순이고 같은 밀리초에도 저장 순서대로 정렬되므로 id 순서가 AI가 돌려준 순서다
	List<AnswerFeedbackItem> findByAnswerIdOrderByIdAsc(String answerId);
}
