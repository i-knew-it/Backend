package com.example.iknewit.user.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 탈퇴 본인 확인. 비밀번호가 있는 계정(이메일 가입)은 password, 없는 계정(소셜 가입)은 메일로 받은 6자리 code를 보낸다
 * (POST /users/me/deletion-code). 계정에 맞지 않는 값만 보내면 400이다.
 */
public record DeleteAccountRequest(
	@Size(max = 72, message = "비밀번호가 올바르지 않습니다.")
	String password,

	@Pattern(regexp = "\\d{6}", message = "인증번호는 6자리 숫자입니다.")
	String code
) {
}
