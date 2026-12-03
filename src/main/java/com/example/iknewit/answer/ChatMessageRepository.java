package com.example.iknewit.answer;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, String> {

	// ULID는 시간순이고 같은 밀리초에도 저장 순서대로 정렬되므로 id 순서가 대화 순서다
	List<ChatMessage> findByAnswerIdOrderByIdAsc(String answerId);

	long countByAnswerIdAndRole(String answerId, ChatRole role);

	Optional<ChatMessage> findFirstByAnswerIdOrderByIdDesc(String answerId);
}
