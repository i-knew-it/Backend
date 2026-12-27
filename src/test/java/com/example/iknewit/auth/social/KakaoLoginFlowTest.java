package com.example.iknewit.auth.social;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 카카오 로그인 전체 흐름(시작 → 콜백 → 토큰 교환 → 사용자 정보 → 가입·로그인)을 가짜 카카오 서버로 검증한다.
 * 카카오는 Spring에 내장된 설정이 없어 토큰 인증 방식과 응답 구조를 직접 맞췄으므로, 실제 HTTP로 주고받는 부분까지 본다.
 * 실제 카카오와의 연결(앱 설정, 동의 화면)은 브라우저로 따로 확인해야 한다.
 */
@SpringBootTest(properties = {"KAKAO_CLIENT_ID=test-rest-key", "KAKAO_CLIENT_SECRET=test-secret"})
@AutoConfigureMockMvc
@Transactional
class KakaoLoginFlowTest {

	private static final String FRONTEND = "http://localhost:3000";
	private static final HttpServer KAKAO = startServer();

	private static volatile String userInfoJson;
	private static volatile String tokenRequestBody;
	private static volatile String tokenRequestAuthorization;
	private static volatile String userInfoAuthorization;

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;

	private static HttpServer startServer() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/oauth/token", exchange -> {
				tokenRequestBody = URLDecoder.decode(
					new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
				tokenRequestAuthorization = exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION);
				respond(exchange, """
					{"token_type":"bearer","access_token":"kakao-access","expires_in":21599,
					 "refresh_token":"kakao-refresh","refresh_token_expires_in":5183999,"scope":"account_email profile_nickname"}""");
			});
			server.createContext("/v2/user/me", exchange -> {
				userInfoAuthorization = exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION);
				respond(exchange, userInfoJson);
			});
			server.start();
			return server;
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void respond(HttpExchange exchange, String json) throws IOException {
		byte[] body = json.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set(HttpHeaders.CONTENT_TYPE, "application/json;charset=UTF-8");
		exchange.sendResponseHeaders(200, body.length);
		exchange.getResponseBody().write(body);
		exchange.close();
	}

	@DynamicPropertySource
	static void kakaoUrls(DynamicPropertyRegistry registry) {
		String base = "http://127.0.0.1:" + KAKAO.getAddress().getPort();
		registry.add("spring.security.oauth2.client.provider.kakao.token-uri", () -> base + "/oauth/token");
		registry.add("spring.security.oauth2.client.provider.kakao.user-info-uri", () -> base + "/v2/user/me");
	}

	@AfterAll
	static void stopServer() {
		KAKAO.stop(0);
	}

	@BeforeEach
	void reset() {
		userInfoJson = null;
		tokenRequestBody = null;
		tokenRequestAuthorization = null;
		userInfoAuthorization = null;
	}

	private static long newKakaoId() {
		return ThreadLocalRandom.current().nextLong(1_000_000_000_000L, 9_000_000_000_000L);
	}

	private static String uniqueEmail() {
		return "kakao-" + UUID.randomUUID() + "@example.com";
	}

	private static String userInfo(long id, String email, boolean valid, boolean verified, String nickname) {
		return """
			{"id":%d,"connected_at":"2026-12-27T00:00:00Z","kakao_account":{"profile_nickname_needs_agreement":false,
			 "profile":{"nickname":"%s"},"has_email":true,"email_needs_agreement":false,
			 "is_email_valid":%s,"is_email_verified":%s,"email":"%s"}}""".formatted(id, nickname, valid, verified, email);
	}

	private MvcResult start() throws Exception {
		return mockMvc.perform(get("/auth/oauth2/authorize/kakao")).andReturn();
	}

	private static String queryOf(MvcResult result, String name) {
		String value = UriComponentsBuilder.fromUriString(result.getResponse().getRedirectedUrl())
			.build().getQueryParams().getFirst(name);
		return value == null ? null : URLDecoder.decode(value, StandardCharsets.UTF_8);
	}

	// 브라우저처럼 시작할 때 받은 세션과 state를 그대로 들고 콜백으로 돌아온다
	private MvcResult login() throws Exception {
		MvcResult started = start();
		return mockMvc.perform(get("/auth/oauth2/callback/kakao")
			.session((MockHttpSession) started.getRequest().getSession(false))
			.param("code", "auth-code").param("state", queryOf(started, "state"))).andReturn();
	}

	@Test
	void 시작_경로는_카카오_로그인_화면으로_보낸다() throws Exception {
		MvcResult result = start();

		assertThat(result.getResponse().getStatus()).isEqualTo(302);
		assertThat(result.getResponse().getRedirectedUrl()).startsWith("https://kauth.kakao.com/oauth/authorize?");
		assertThat(queryOf(result, "client_id")).isEqualTo("test-rest-key");
		assertThat(queryOf(result, "response_type")).isEqualTo("code");
		assertThat(queryOf(result, "redirect_uri")).isEqualTo("http://localhost/auth/oauth2/callback/kakao");
		assertThat(queryOf(result, "scope")).contains("account_email", "profile_nickname");
		assertThat(queryOf(result, "state")).isNotBlank();
	}

	@Test
	void 처음_로그인하면_카카오_계정으로_가입되고_쿠키만_받아_프론트로_간다() throws Exception {
		long id = newKakaoId();
		String email = uniqueEmail();
		userInfoJson = userInfo(id, email, true, true, "카카오유저");

		MvcResult result = login();

		assertThat(result.getResponse().getRedirectedUrl()).isEqualTo(FRONTEND + "/auth/callback");
		assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).startsWith("refreshToken=").contains("HttpOnly");
		User created = userRepository.findByEmailAndDeletedAtIsNull(email).orElseThrow();
		assertThat(created.getProvider()).isEqualTo(AuthProvider.KAKAO);
		assertThat(created.getProviderId()).isEqualTo(String.valueOf(id));
		assertThat(created.getNickname()).startsWith("카카오유저");

		// 카카오는 키를 본문으로 받는다. Basic 헤더로 보내면 실제 카카오에서 토큰 교환이 실패한다
		assertThat(tokenRequestBody).contains("grant_type=authorization_code", "code=auth-code",
			"client_id=test-rest-key", "client_secret=test-secret",
			"redirect_uri=http://localhost/auth/oauth2/callback/kakao");
		assertThat(tokenRequestAuthorization).isNull();
		assertThat(userInfoAuthorization).isEqualTo("Bearer kakao-access");
	}

	@Test
	void 카카오에서_이메일을_바꾸고_로그인하면_같은_계정의_이메일이_바뀐다() throws Exception {
		long id = newKakaoId();
		String email = uniqueEmail();
		String changedEmail = uniqueEmail();
		userInfoJson = userInfo(id, email, true, true, "tester");
		login();
		String userId = userRepository.findByEmailAndDeletedAtIsNull(email).orElseThrow().getId();

		userInfoJson = userInfo(id, changedEmail, true, true, "tester");
		MvcResult again = login();

		assertThat(again.getResponse().getRedirectedUrl()).isEqualTo(FRONTEND + "/auth/callback");
		assertThat(userRepository.findByEmailAndDeletedAtIsNull(changedEmail).orElseThrow().getId()).isEqualTo(userId);
		assertThat(userRepository.findByEmailAndDeletedAtIsNull(email)).isEmpty();
	}

	@Test
	void 같은_이메일의_구글_계정이_있으면_자동_연동하지_않고_거절한다() throws Exception {
		String email = uniqueEmail();
		userRepository.saveAndFlush(User.builder().email(email).nickname(TestNicknames.unique("구글회원"))
			.provider(AuthProvider.GOOGLE).providerId("g-" + UUID.randomUUID()).build());
		userInfoJson = userInfo(newKakaoId(), email, true, true, "tester");

		MvcResult result = login();

		assertThat(result.getResponse().getRedirectedUrl()).isEqualTo(FRONTEND + "/login?error=EMAIL_ALREADY_EXISTS");
		assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
	}

	@Test
	void 이메일이_만료됐거나_동의하지_않았으면_EMAIL_NOT_VERIFIED다() throws Exception {
		userInfoJson = userInfo(newKakaoId(), uniqueEmail(), false, true, "tester");
		assertThat(login().getResponse().getRedirectedUrl()).isEqualTo(FRONTEND + "/login?error=EMAIL_NOT_VERIFIED");

		userInfoJson = "{\"id\":" + newKakaoId() + ",\"kakao_account\":{\"email_needs_agreement\":true}}";
		assertThat(login().getResponse().getRedirectedUrl()).isEqualTo(FRONTEND + "/login?error=EMAIL_NOT_VERIFIED");
	}

	@Test
	void 동의_화면에서_취소하면_토큰을_요청하지_않고_OAUTH_FAILED다() throws Exception {
		MvcResult started = start();
		MvcResult result = mockMvc.perform(get("/auth/oauth2/callback/kakao")
			.session((MockHttpSession) started.getRequest().getSession(false))
			.param("error", "access_denied").param("state", queryOf(started, "state"))).andReturn();

		assertThat(result.getResponse().getRedirectedUrl()).isEqualTo(FRONTEND + "/login?error=OAUTH_FAILED");
		assertThat(tokenRequestBody).isNull();
	}
}
