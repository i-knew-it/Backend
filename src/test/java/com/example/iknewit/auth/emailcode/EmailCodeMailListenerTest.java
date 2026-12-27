package com.example.iknewit.auth.emailcode;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.common.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;

// 메일 내용만 확인한다(스프링 컨텍스트 없음). 실제 발송은 로컬 Mailpit으로 한 번 확인했다(2026-12-11 일지)
class EmailCodeMailListenerTest {

	private final EmailCodeMailListener listener = new EmailCodeMailListener(null,
		new AppProperties("http://localhost:3000", "/auth/callback", "/login", "/reset-password",
			"no-reply@anunjul.app", "/auth"));

	private SimpleMailMessage build(EmailCodePurpose purpose) {
		return listener.buildMessage(new EmailCodeRequested("someone@example.com", purpose, "012345"));
	}

	@Test
	void 제목은_목적과_인증번호를_함께_적는다() {
		assertThat(build(EmailCodePurpose.SIGNUP).getSubject()).isEqualTo("[아는 줄 알았어] 회원가입 인증번호");
		assertThat(build(EmailCodePurpose.ACCOUNT_DELETE).getSubject()).isEqualTo("[아는 줄 알았어] 회원 탈퇴 인증번호");
		assertThat(build(EmailCodePurpose.ACCOUNT_RESTORE).getSubject()).isEqualTo("[아는 줄 알았어] 계정 복구 인증번호");
	}

	@Test
	void 본문에_앞자리_0을_포함한_6자리_번호와_유효_시간이_있고_받는_사람과_발신_주소가_맞다() {
		SimpleMailMessage message = build(EmailCodePurpose.ACCOUNT_RESTORE);

		assertThat(message.getText()).contains("\n012345\n").contains("10분");
		assertThat(message.getTo()).containsExactly("someone@example.com");
		assertThat(message.getFrom()).isEqualTo("no-reply@anunjul.app");
	}

	@Test
	void 탈퇴_메일은_비밀번호가_아니라_구글_계정_보안을_안내한다() {
		// 탈퇴 인증번호는 비밀번호가 없는 구글 계정에만 간다
		assertThat(build(EmailCodePurpose.ACCOUNT_DELETE).getText()).contains("구글·카카오 계정").doesNotContain("비밀번호");
	}
}
