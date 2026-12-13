package com.example.iknewit.card.dto;

import com.example.iknewit.card.ReviewStatus;
import com.example.iknewit.common.LevelType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 스터디 카드. 앞면은 question(질문 원문)과 분야, 뒷면은 keyPoints(채점 기준의 핵심 답변)와
 * 그 질문을 마지막으로 풀었을 때의 피드백(correct: 맞게 설명한 부분, mistakes: 빠뜨리거나 틀린 부분)이다.
 * answerId로 그날의 노트(GET /notes/{answerId})를 열 수 있다.
 */
public record CardResponse(
	String cardId,
	String questionId,
	String answerId,
	String conceptTag,
	LevelType difficulty,
	String question,
	LocalDate answeredDate,
	ReviewStatus reviewStatus,
	boolean hasMistakes,
	Instant lastStudiedAt,
	List<String> keyPoints,
	List<CardFeedback> correct,
	List<CardFeedback> mistakes
) {
}
