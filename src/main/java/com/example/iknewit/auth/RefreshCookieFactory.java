package com.example.iknewit.auth;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.config.AppProperties;
import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

// HttpOnly(JS 접근 차단), Secure(HTTPS만), SameSite=Strict(CSRF 완화), Path=refresh 요청 경로(기본 /auth, 설정으로 변경)
@Component
public class RefreshCookieFactory {

	public static final String NAME = "refreshToken";

	private final JwtProvider jwtProvider;
	private final String path;

	public RefreshCookieFactory(JwtProvider jwtProvider, AppProperties appProperties) {
		this.jwtProvider = jwtProvider;
		this.path = validatedPath(appProperties.refreshCookiePath());
	}

	public ResponseCookie create(String refreshToken) {
		return build(refreshToken, jwtProvider.refreshTokenExpiration());
	}

	// 브라우저가 쓸모없어진 쿠키를 계속 보내지 않도록 만료시킨다 (Max-Age=0).
	// 발급할 때와 Path가 같아야 브라우저가 같은 쿠키로 보고 지운다
	public ResponseCookie expire() {
		return build("", Duration.ZERO);
	}

	private ResponseCookie build(String value, Duration maxAge) {
		return ResponseCookie.from(NAME, value)
			.httpOnly(true)
			.secure(true)
			.sameSite("Strict")
			.path(path)
			.maxAge(maxAge)
			.build();
	}

	// 잘못된 값(빈 값, 슬래시로 시작하지 않음, 쿠키 속성 구분자 포함)이면 쿠키가 엉뚱하게 만들어지므로 기동 때 막는다
	private static String validatedPath(String path) {
		if (path == null || !path.startsWith("/") || path.contains(";") || path.contains(",") || path.chars().anyMatch(Character::isWhitespace)) {
			throw new IllegalStateException("app.refresh-cookie-path는 '/'로 시작하는 경로여야 합니다.");
		}
		return path;
	}
}
