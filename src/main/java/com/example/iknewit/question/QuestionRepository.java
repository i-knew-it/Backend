package com.example.iknewit.question;

import com.example.iknewit.common.LevelType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QuestionRepository extends JpaRepository<Question, String> {

	// 분야+수준에 맞는 질문 ID. 질문 본문과 채점 기준은 선정에 필요 없어서 ID만 읽는다
	@Query("select q.id from Question q where q.conceptTag = :conceptTag and q.difficulty = :difficulty")
	List<String> findIdsByConceptTagAndDifficulty(@Param("conceptTag") String conceptTag,
		@Param("difficulty") LevelType difficulty);
}
