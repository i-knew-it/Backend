package com.example.iknewit.common.config;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
	// 쉼표로 여러 origin 가능 (CORS 허용 목록)
	String frontendUrl,
	@DefaultValue("/auth/callback") String oauth2SuccessPath,
	@DefaultValue("/login") String oauth2FailurePath,
	// 비밀번호 재설정 메일 링크: {frontend}{경로}?token=...
	@DefaultValue("/reset-password") String passwordResetPath,
	// 메일 발신 주소 (운영에서는 SES에서 인증된 주소여야 함)
	@DefaultValue("no-reply@anunjul.app") String mailFrom,
	// Refresh Token 쿠키의 Path. 브라우저가 보는 경로와 같아야 쿠키가 전송된다.
	// 프론트가 /api/... 로 API를 프록시하면(예: Vercel rewrite) 브라우저에서는 /api/auth 이므로 그 값으로 바꾼다
	@DefaultValue("/auth") String refreshCookiePath
) {

	// 끝의 슬래시는 CORS 정확 일치 비교와 URL 조합을 깨뜨리므로 제거
	public List<String> frontendOrigins() {
		return Arrays.stream(frontendUrl.split(","))
			.map(String::trim)
			.filter(origin -> !origin.isEmpty())
			.map(origin -> origin.endsWith("/") ? origin.substring(0, origin.length() - 1) : origin)
			.toList();
	}

	// 소셜 로그인 후 리다이렉트할 기준 주소 (첫 번째 origin)
	public String primaryFrontendUrl() {
		return frontendOrigins().get(0);
	}
}
