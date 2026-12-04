package com.example.iknewit.ai;

/**
 * 학습 노트 생성 결과. content는 마크다운 본문이고, usage는 응답에 토큰 정보가 없으면 null이다.
 */
public record NoteResult(String content, TokenUsage usage) {
}
