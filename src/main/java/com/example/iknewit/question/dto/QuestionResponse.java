package com.example.iknewit.question.dto;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerStatus;
import com.example.iknewit.answer.FeedbackStatus;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.question.Question;
import java.time.LocalDate;

/**
 * 오늘의 질문 응답. 채점 기준(evaluation_criteria)은 정답 힌트라 절대 내려주지 않는다.
 * answered·answerId·feedbackStatus는 오늘(사용자 타임존 기준) 이미 답변했는지와 그 답변의 AI 피드백 상태이고,
 * learningCompleted는 그 답변의 학습을 이미 완료했는지다(답변 전에는 false, null, null, false).
 */
public record QuestionResponse(
	String id,
	String content,
	String conceptTag,
	LevelType difficulty,
	LocalDate assignedDate,
	boolean answered,
	String answerId,
	FeedbackStatus feedbackStatus,
	boolean learningCompleted
) {

	// todayAnswer는 오늘 아직 답변하지 않았으면 null
	public static QuestionResponse of(Question question, LocalDate assignedDate, Answer todayAnswer) {
		return new QuestionResponse(question.getId(), question.getContent(), question.getConceptTag(),
			question.getDifficulty(), assignedDate,
			todayAnswer != null,
			todayAnswer != null ? todayAnswer.getId() : null,
			todayAnswer != null ? todayAnswer.getFeedbackStatus() : null,
			todayAnswer != null && todayAnswer.getStatus() == AnswerStatus.COMPLETED);
	}
}
