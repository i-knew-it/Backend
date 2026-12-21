package com.example.iknewit.auth.dto;

/**
 * 이메일 인증 결과. verificationToken을 가입 요청(POST /auth/signup)에 그대로 실어 보낸다.
 * expiresInSeconds가 지나면 다시 인증해야 한다
 */
public record VerifyEmailResponse(String verificationToken, long expiresInSeconds) {
}
