package com.example.iknewit.auth.dto;

// 로그인·가입 응답에 담기는 사용자 요약. onboardingCompleted는 응답을 만든 시점의 값이다
// (프론트는 온보딩을 마치면 자신의 상태를 갱신하고, 새로고침 후에는 GET /users/me로 다시 받는다)
public record UserSummary(String id, String email, String nickname, boolean onboardingCompleted) {
}
