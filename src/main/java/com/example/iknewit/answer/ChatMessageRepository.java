package com.example.iknewit.answer;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, String> {

	// 답변을 수정하면 옛 답변을 보고 나눈 꼬리 질문 대화를 모두 지운다(새 답변 기준으로 처음부터 다시 시작한다)
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from ChatMessage m where m.answer.id = :answerId")
	int deleteByAnswerId(@Param("answerId") String answerId);

	// ULID는 시간순이고 같은 밀리초에도 저장 순서대로 정렬되므로 id 순서가 대화 순서다
	List<ChatMessage> findByAnswerIdOrderByIdAsc(String answerId);

	long countByAnswerIdAndRole(String answerId, ChatRole role);

	Optional<ChatMessage> findFirstByAnswerIdOrderByIdDesc(String answerId);
}
