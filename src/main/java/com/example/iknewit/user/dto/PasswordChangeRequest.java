package com.example.iknewit.user.dto;

import com.example.iknewit.auth.PasswordPolicy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 로그인한 상태의 비밀번호 변경. 새 비밀번호 규칙은 가입과 같다
public record PasswordChangeRequest(
	@NotBlank(message = "현재 비밀번호를 입력해주세요.")
	@Size(max = 72, message = "현재 비밀번호가 올바르지 않습니다.")
	String currentPassword,

	@NotBlank(message = "새 비밀번호를 입력해주세요.")
	@Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE)
	String newPassword,

	@NotBlank(message = "새 비밀번호 확인을 입력해주세요.")
	String newPasswordConfirm
) {
}
