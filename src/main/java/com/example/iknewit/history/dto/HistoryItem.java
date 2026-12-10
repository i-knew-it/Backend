package com.example.iknewit.history.dto;

import com.example.iknewit.answer.FeedbackStatus;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.note.NoteStatus;
import java.time.LocalDate;

/**
 * 학습 기록 목록의 한 항목(제출한 답변 1건). 답변 본문과 채점 기준은 담지 않는다(상세는 답변·노트 API로 본다).
 * noteStatus는 노트가 없으면(학습 완료 전이거나 노트 기능 이전에 완료) null이다.
 */
public record HistoryItem(
	String answerId,
	LocalDate answeredDate,
	String questionContent,
	String conceptTag,
	LevelType difficulty,
	FeedbackStatus feedbackStatus,
	boolean learningCompleted,
	NoteStatus noteStatus) {
}
