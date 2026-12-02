package com.example.iknewit.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.config.AppProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class RefreshCookieFactoryTest {

	private final JwtProvider jwtProvider = mock(JwtProvider.class);

	private RefreshCookieFactory factory(String path) {
		when(jwtProvider.refreshTokenExpiration()).thenReturn(Duration.ofDays(7));
		return new RefreshCookieFactory(jwtProvider,
			new AppProperties("http://localhost:3000", "/auth/callback", "/login", "/reset-password",
				"no-reply@anunjul.app", path));
	}

	@Test
	void 기본_Path는_auth다() {
		RefreshCookieFactory factory = factory("/auth");

		assertThat(factory.create("token-value").toString())
			.contains("refreshToken=token-value", "Path=/auth", "HttpOnly", "Secure", "SameSite=Strict", "Max-Age=604800");
	}

	@Test
	void 설정한_Path로_발급한다() {
		RefreshCookieFactory factory = factory("/api/auth");

		assertThat(factory.create("token-value").toString())
			.contains("Path=/api/auth", "HttpOnly", "Secure", "SameSite=Strict")
			.doesNotContain("Path=/auth;");
	}

	@Test
	void 만료_쿠키도_발급할_때와_같은_Path를_쓴다() {
		// 브라우저는 Path가 다르면 다른 쿠키로 보고 지우지 않는다
		RefreshCookieFactory factory = factory("/api/auth");

		assertThat(factory.expire().toString()).contains("refreshToken=", "Max-Age=0", "Path=/api/auth", "HttpOnly");
	}

	@Test
	void 잘못된_Path면_기동_때_막는다() {
		for (String invalid : new String[] {null, "", "auth", "api/auth", "/api/auth; Domain=evil.com", "/a,b", "/api auth"}) {
			assertThatThrownBy(() -> factory(invalid))
				.as("Path: %s", invalid)
				.isInstanceOf(IllegalStateException.class);
		}
	}
}
