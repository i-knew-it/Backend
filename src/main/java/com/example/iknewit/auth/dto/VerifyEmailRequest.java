package com.example.iknewit.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 가입 전 이메일 인증번호 확인 요청 (POST /auth/verify-email) */
public record VerifyEmailRequest(
	@NotBlank(message = "이메일을 입력해주세요.")
	@Email(message = "올바른 이메일 형식이 아닙니다.")
	@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
	String email,

	@NotBlank(message = "인증번호를 입력해주세요.")
	@Size(max = 6, message = "인증번호는 6자리입니다.")
	String code
) {
}
