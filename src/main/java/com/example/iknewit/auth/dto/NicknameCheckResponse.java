package com.example.iknewit.auth.dto;

// available: 지금 이 닉네임으로 가입할 수 있는지(참고용, 가입 시 한 번 더 확인한다)
public record NicknameCheckResponse(boolean available) {
}
