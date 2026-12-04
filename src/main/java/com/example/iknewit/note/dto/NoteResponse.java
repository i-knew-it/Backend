package com.example.iknewit.note.dto;

import com.example.iknewit.note.NoteStatus;

/**
 * 학습 노트 조회·재생성 응답. content는 마크다운 본문이고 COMPLETED일 때만 값이 있다(PENDING·FAILED면 null).
 */
public record NoteResponse(String answerId, NoteStatus status, String content) {
}
