package com.example.iknewit.note.dto;

import java.util.List;

/** 완료된 학습 노트 전체(답변일 오름차순). 프론트가 화면에 그린 뒤 PDF로 만든다. */
public record NoteExportResponse(List<ExportedNote> notes) {
}
