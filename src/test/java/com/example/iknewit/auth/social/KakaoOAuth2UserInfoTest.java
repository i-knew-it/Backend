package com.example.iknewit.auth.social;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.user.AuthProvider;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class KakaoOAuth2UserInfoTest {

	private static OAuth2UserInfo withEmailFlags(Object valid, Object verified) {
		Map<String, Object> account = new HashMap<>();
		account.put("email", "user@kakao.com");
		account.put("is_email_valid", valid);
		account.put("is_email_verified", verified);
		return new KakaoOAuth2UserInfo(Map.of("id", 1L, "kakao_account", account));
	}

	@Test
	void 카카오_사용자_정보_응답을_공통_형태로_변환한다() {
		OAuth2UserInfo info = OAuth2UserInfoFactory.create("kakao", Map.of(
			"id", 4123456789L,
			"kakao_account", Map.of("email", "user@kakao.com", "is_email_valid", true, "is_email_verified", true,
				"profile", Map.of("nickname", "홍길동"))));

		assertThat(info.provider()).isEqualTo(AuthProvider.KAKAO);
		assertThat(info.providerId()).isEqualTo("4123456789");
		assertThat(info.email()).isEqualTo("user@kakao.com");
		assertThat(info.emailVerified()).isTrue();
		assertThat(info.displayName()).isEqualTo("홍길동");
	}

	@Test
	void 이메일은_유효하고_인증됐을_때만_인증된_것으로_본다() {
		assertThat(withEmailFlags(true, true).emailVerified()).isTrue();
		// 다른 카카오계정에 쓰여 만료된 이메일
		assertThat(withEmailFlags(false, true).emailVerified()).isFalse();
		assertThat(withEmailFlags(true, false).emailVerified()).isFalse();
		assertThat(withEmailFlags(null, null).emailVerified()).isFalse();
	}

	@Test
	void 동의하지_않아_항목이_없어도_예외_없이_빈_값이다() {
		for (Map<String, Object> attributes : java.util.List.<Map<String, Object>>of(
			Map.of("id", 1L), Map.of("id", 1L, "kakao_account", Map.of()))) {
			OAuth2UserInfo info = new KakaoOAuth2UserInfo(attributes);
			assertThat(info.providerId()).isEqualTo("1");
			assertThat(info.email()).isNull();
			assertThat(info.emailVerified()).isFalse();
			assertThat(info.displayName()).isNull();
		}
		assertThat(new KakaoOAuth2UserInfo(Map.of()).providerId()).isNull();
	}
}
