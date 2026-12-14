package com.example.iknewit.note.dto;

import com.example.iknewit.common.LevelType;
import java.time.LocalDate;

/** 내보내기용 노트 한 건: 답변일·분야·수준·질문 원문과 노트 마크다운. */
public record ExportedNote(
	String answerId,
	LocalDate answeredDate,
	String conceptTag,
	LevelType difficulty,
	String question,
	String content
) {
}
