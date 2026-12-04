package com.example.iknewit.note;

/**
 * 학습 노트 생성을 시작하라는 신호. 학습 완료(명시적 완료, 이탈 자동 완료가 같은 완료 지점을 거친다)와 재생성 선점이
 * 발행하고, 커밋 뒤에 {@link NoteGenerator}가 받아 별도 스레드에서 생성한다.
 */
public record NoteRequested(String answerId) {
}
