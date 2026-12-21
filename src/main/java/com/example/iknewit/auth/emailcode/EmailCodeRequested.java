package com.example.iknewit.auth.emailcode;

/** 확인 코드 메일을 보내라는 신호. 커밋 뒤에 {@link EmailCodeMailListener}가 받아 비동기로 보낸다. 코드 원문은 메일에만 쓴다. */
public record EmailCodeRequested(String email, EmailCodePurpose purpose, String code) {
}
