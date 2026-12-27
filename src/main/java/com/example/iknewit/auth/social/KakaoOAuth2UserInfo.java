package com.example.iknewit.auth.social;

import com.example.iknewit.user.AuthProvider;
import java.util.Map;

/**
 * 카카오 사용자 정보(/v2/user/me) 응답: id(숫자), kakao_account{email, is_email_valid, is_email_verified, profile{nickname}}.
 * 동의하지 않은 항목은 응답에 아예 없으므로 중간 객체가 없는 경우도 처리한다
 */
public record KakaoOAuth2UserInfo(Map<String, Object> attributes) implements OAuth2UserInfo {

	@Override
	public AuthProvider provider() {
		return AuthProvider.KAKAO;
	}

	@Override
	public String providerId() {
		return stringOrNull(attributes, "id");
	}

	@Override
	public String email() {
		return stringOrNull(account(), "email");
	}

	@Override
	public boolean emailVerified() {
		// is_email_valid=false는 그 이메일이 다른 카카오계정에 쓰여 만료됐다는 뜻이다. 예전에 인증했더라도 지금 이 사람의
		// 이메일이라고 볼 수 없으므로 둘 다 true일 때만 인증된 것으로 본다
		return Boolean.TRUE.equals(account().get("is_email_valid"))
			&& Boolean.TRUE.equals(account().get("is_email_verified"));
	}

	@Override
	public String displayName() {
		return stringOrNull(mapOrEmpty(account().get("profile")), "nickname");
	}

	private Map<?, ?> account() {
		return mapOrEmpty(attributes.get("kakao_account"));
	}

	private static Map<?, ?> mapOrEmpty(Object value) {
		return value instanceof Map<?, ?> map ? map : Map.of();
	}

	private static String stringOrNull(Map<?, ?> source, String key) {
		Object value = source.get(key);
		return value == null ? null : value.toString();
	}
}
