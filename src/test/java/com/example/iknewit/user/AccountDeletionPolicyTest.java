package com.example.iknewit.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.auth.social.FrontendRedirector;
import com.example.iknewit.common.config.AppProperties;
import com.example.iknewit.common.exception.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

// 복구 기한 표시와 구글 로그인 실패 리다이렉트에 싣는 기한(DB 없음)
class AccountDeletionPolicyTest {

	private final AccountDeletionPolicy policy = new AccountDeletionPolicy(Duration.ofDays(30));

	@Test
	void 복구_기한은_사용자_시간대의_날짜와_시각으로_보여주고_분_아래는_버린다() {
		// 2026-12-11 10:15:42 (서울) 탈퇴 → 2027-01-10 10:15:42까지 복구 가능
		Instant deletedAt = Instant.parse("2026-12-11T01:15:42Z");

		assertThat(policy.describeDeadline(deletedAt, "Asia/Seoul")).isEqualTo("2027-01-10 10:15 (Asia/Seoul)");
		assertThat(policy.describeDeadline(deletedAt, "America/New_York")).isEqualTo("2027-01-09 20:15 (America/New_York)");
	}

	@Test
	void 유예_안내_예외는_메시지와_UTC_기한을_함께_담는다() {
		PendingDeletionException e = policy.pendingDeletion(Instant.parse("2026-12-11T01:15:42.123456Z"), "Asia/Seoul");

		assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_PENDING_DELETION);
		assertThat(e.getMessage()).contains("2027-01-10 10:15 (Asia/Seoul)");
		assertThat(e.getRestoreUntil()).isEqualTo(Instant.parse("2027-01-10T01:15:42Z"));
	}

	@Test
	void 구글_로그인_실패_리다이렉트에_오류_코드와_복구_기한을_싣는다() throws Exception {
		FrontendRedirector redirector = new FrontendRedirector(new AppProperties("http://localhost:3000",
			"/auth/callback", "/login", "/reset-password", "no-reply@anunjul.app", "/auth"));
		MockHttpServletResponse response = new MockHttpServletResponse();

		redirector.failure(response, ErrorCode.ACCOUNT_PENDING_DELETION,
			Map.of("restoreUntil", Instant.parse("2027-01-10T01:15:42Z").toString()));

		assertThat(response.getRedirectedUrl())
			.isEqualTo("http://localhost:3000/login?error=ACCOUNT_PENDING_DELETION&restoreUntil=2027-01-10T01:15:42Z");
	}
}
