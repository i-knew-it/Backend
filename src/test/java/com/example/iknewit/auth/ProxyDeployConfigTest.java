package com.example.iknewit.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * 프록시 배포(프론트가 /api/... 를 EC2로 전달) 설정이 환경변수로 바뀌는지 검증한다.
 * 운영과 같은 값을 속성으로 주입해서, 쿠키 Path와 Google 콜백 주소가 실제로 그 값으로 만들어지는지 본다.
 * 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다.
 */
@SpringBootTest(properties = {
	"REFRESH_COOKIE_PATH=/api/auth",
	"GOOGLE_REDIRECT_URI=https://anunjul.vercel.app/api/auth/oauth2/callback/google",
	"KAKAO_REDIRECT_URI=https://anunjul.vercel.app/api/auth/oauth2/callback/kakao"
})
@AutoConfigureMockMvc
@Transactional
class ProxyDeployConfigTest {

	private static final String PROXY_REDIRECT_URI = "https://anunjul.vercel.app/api/auth/oauth2/callback/google";

	@Autowired
	MockMvc mockMvc;
	@Autowired
	com.example.iknewit.auth.jwt.JwtProvider jwtProvider;
	@Autowired
	ClientRegistrationRepository clientRegistrations;

	private MvcResult signup() throws Exception {
		String email = "proxy-" + UUID.randomUUID() + "@example.com";
		String body = "{\"email\":\"" + email + "\",\"password\":\"Test1234!aB\","
			+ "\"passwordConfirm\":\"Test1234!aB\",\"nickname\":\"proxy\",\"verificationToken\":\""
			+ jwtProvider.createEmailVerificationToken(com.example.iknewit.user.Emails.normalize(email), java.time.Duration.ofMinutes(30)) + "\"}";
		return mockMvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	@Test
	void 환경변수로_지정한_Path로_Refresh_쿠키를_발급한다() throws Exception {
		MvcResult result = signup();

		assertThat(result.getResponse().getStatus()).isEqualTo(201);
		assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE))
			.contains("refreshToken=", "Path=/api/auth", "HttpOnly", "Secure", "SameSite=Strict")
			.doesNotContain("Path=/auth;");
	}

	@Test
	void 로그아웃의_쿠키_삭제도_같은_Path를_쓴다() throws Exception {
		String setCookie = signup().getResponse().getHeader(HttpHeaders.SET_COOKIE);
		String refreshToken = setCookie.substring("refreshToken=".length(), setCookie.indexOf(';'));

		MvcResult logout = mockMvc.perform(post("/auth/logout").cookie(new Cookie("refreshToken", refreshToken))).andReturn();

		assertThat(logout.getResponse().getHeader(HttpHeaders.SET_COOKIE))
			.contains("refreshToken=", "Max-Age=0", "Path=/api/auth", "HttpOnly");
	}

	@Test
	void Google_콜백_주소를_환경변수의_값으로_쓴다() {
		assertThat(clientRegistrations.findByRegistrationId("google").getRedirectUri()).isEqualTo(PROXY_REDIRECT_URI);
	}

	@Test
	void 카카오_콜백_주소도_환경변수의_값으로_쓴다() {
		assertThat(clientRegistrations.findByRegistrationId("kakao").getRedirectUri())
			.isEqualTo("https://anunjul.vercel.app/api/auth/oauth2/callback/kakao");
	}

	@Test
	void 소셜_로그인_시작이_Google에_넘기는_redirect_uri도_그_값이다() throws Exception {
		MvcResult result = mockMvc.perform(get("/auth/oauth2/authorize/google")).andReturn();

		assertThat(result.getResponse().getStatus()).isEqualTo(302);
		// 인코딩 여부와 무관하게 쿼리 값을 읽어서 비교한다
		String location = result.getResponse().getHeader(HttpHeaders.LOCATION);
		String redirectUri = UriComponentsBuilder.fromUriString(location).build().getQueryParams().getFirst("redirect_uri");
		assertThat(redirectUri).isNotNull();
		assertThat(UriUtils.decode(redirectUri, StandardCharsets.UTF_8)).isEqualTo(PROXY_REDIRECT_URI);
	}
}
