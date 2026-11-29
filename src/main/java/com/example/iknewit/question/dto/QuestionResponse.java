package com.example.iknewit.question.dto;

import com.example.iknewit.common.LevelType;
import com.example.iknewit.question.Question;
import java.time.LocalDate;

// 오늘의 질문 응답. 채점 기준(evaluation_criteria)은 정답 힌트라 절대 내려주지 않는다
public record QuestionResponse(
	String id,
	String content,
	String conceptTag,
	LevelType difficulty,
	LocalDate assignedDate
) {

	public static QuestionResponse of(Question question, LocalDate assignedDate) {
		return new QuestionResponse(question.getId(), question.getContent(), question.getConceptTag(),
			question.getDifficulty(), assignedDate);
	}
}
