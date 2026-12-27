package com.example.iknewit.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/**
 * 배포 환경변수를 아무것도 주지 않았을 때(로컬)의 기본 동작이 그대로인지 검증한다.
 * 프록시 설정을 추가해도 로컬 개발 흐름(프론트가 API를 직접 호출)이 바뀌면 안 된다.
 * 로컬 DB가 떠 있어야 하고 local 프로필로 실행.
 */
@SpringBootTest
class DefaultDeployConfigTest {

	@Autowired
	Environment environment;
	@Autowired
	ClientRegistrationRepository clientRegistrations;

	@Test
	void Google_콜백은_요청_주소에서_자동_계산하는_템플릿이_기본이다() {
		assertThat(clientRegistrations.findByRegistrationId("google").getRedirectUri())
			.isEqualTo("{baseUrl}/auth/oauth2/callback/{registrationId}");
	}

	@Test
	void 카카오_콜백도_요청_주소에서_자동_계산하는_템플릿이_기본이다() {
		assertThat(clientRegistrations.findByRegistrationId("kakao").getRedirectUri())
			.isEqualTo("{baseUrl}/auth/oauth2/callback/{registrationId}");
	}

	@Test
	void 쿠키_Path_기본값은_auth다() {
		assertThat(environment.getProperty("app.refresh-cookie-path")).isEqualTo("/auth");
	}

	@Test
	void 프록시_헤더_신뢰는_기본으로_꺼져_있다() {
		// 신뢰할 프록시 없이 켜면 X-Forwarded-For 위조로 IP 기준 로그인 시도 제한을 피할 수 있다
		assertThat(environment.getProperty("server.forward-headers-strategy")).isEqualTo("none");
	}
}
