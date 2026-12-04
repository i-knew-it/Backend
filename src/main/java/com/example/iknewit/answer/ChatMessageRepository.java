package com.example.iknewit.answer;

import java.time.Instant;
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

	/**
	 * until 시각까지 저장된 대화를 대화 순서로 읽는다. 학습 노트가 "완료 시점의 대화"만 입력으로 쓰게 하는 용도다
	 * (노트 행이 학습 완료 트랜잭션에서 만들어지므로 그 생성 시각이 완료 시점이다). 완료 뒤에도 채팅은 계속할 수 있어서,
	 * 거르지 않으면 재생성할 때 완료 뒤의 대화가 섞인다.
	 */
	List<ChatMessage> findByAnswerIdAndCreatedAtLessThanEqualOrderByIdAsc(String answerId, Instant until);

	long countByAnswerIdAndRole(String answerId, ChatRole role);

	Optional<ChatMessage> findFirstByAnswerIdOrderByIdDesc(String answerId);
}
