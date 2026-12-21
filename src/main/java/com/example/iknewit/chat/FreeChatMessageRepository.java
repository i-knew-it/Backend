package com.example.iknewit.chat;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FreeChatMessageRepository extends JpaRepository<FreeChatMessage, String> {

	// ULID는 시간순이고 같은 밀리초에도 저장 순서대로 정렬되므로 id 순서가 대화 순서다. 최근 것부터(내림차순) 읽는다
	List<FreeChatMessage> findTop50ByUserIdOrderByIdDesc(String userId);

	List<FreeChatMessage> findTop20ByUserIdOrderByIdDesc(String userId);

	Optional<FreeChatMessage> findFirstByUserIdOrderByIdDesc(String userId);

	long countByUserId(String userId);
}
