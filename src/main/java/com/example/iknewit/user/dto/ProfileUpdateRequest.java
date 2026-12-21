package com.example.iknewit.user.dto;

import com.example.iknewit.user.Nickname;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

// 마이페이지 프로필 수정. 지금은 닉네임만 바꿀 수 있다(검증 규칙은 가입과 같다)
public record ProfileUpdateRequest(
	@NotBlank(message = "닉네임을 입력해주세요.")
	@Pattern(regexp = Nickname.REGEX, message = Nickname.MESSAGE)
	String nickname
) {
}
