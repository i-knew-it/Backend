package com.example.iknewit.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 탈퇴 유예 중인 계정 복구(POST /auth/account/restore)의 요청 본문. 비밀번호로 가입한 계정은 password, 구글 계정은
 * 메일로 받은 6자리 code를 보낸다. 인증번호는 먼저 POST /auth/account/restore/code로 받는다(그 요청은 204만 준다).
 */
public record RestoreAccountRequest(
	@NotBlank(message = "이메일을 입력해주세요.")
	@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
	String email,

	@Size(max = 72, message = "이메일 또는 비밀번호가 올바르지 않습니다.")
	String password,

	@Pattern(regexp = "\\d{6}", message = "인증번호는 6자리 숫자입니다.")
	String code
) {
}
