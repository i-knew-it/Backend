package com.example.iknewit.auth.dto;

import com.example.iknewit.auth.PasswordPolicy;
import com.example.iknewit.user.Nickname;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignupRequest(
	@NotBlank(message = "이메일을 입력해주세요.")
	@Email(message = "올바른 이메일 형식이 아닙니다.")
	@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
	String email,

	@NotBlank(message = "비밀번호를 입력해주세요.")
	@Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE)
	String password,

	@NotBlank(message = "비밀번호 확인을 입력해주세요.")
	String passwordConfirm,

	@NotBlank(message = "닉네임을 입력해주세요.")
	@Pattern(regexp = Nickname.REGEX, message = Nickname.MESSAGE)
	String nickname,

	// POST /auth/verify-email로 받은 이메일 인증 토큰. 없거나 만료·위조됐거나 email과 다르면 400 EMAIL_VERIFICATION_REQUIRED
	// (형식 검증 대신 서비스에서 확인해 어떤 경우든 같은 에러 코드로 내려준다)
	@Size(max = 2048, message = "이메일 인증 토큰이 올바르지 않습니다.")
	String verificationToken
) {
}
