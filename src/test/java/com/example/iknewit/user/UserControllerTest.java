package com.example.iknewit.user;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.AuthResult;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.auth.social.GoogleOAuth2UserInfo;
import com.example.iknewit.auth.social.SocialAuthService;
import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserControllerTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	SocialAuthService socialAuthService;

	private User saveEmailUser(String nickname) {
		return userRepository.saveAndFlush(User.builder()
			.email("me-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique(nickname))
			.provider(AuthProvider.EMAIL)
			.build());
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	@Test
	void 이메일_가입_사용자의_내_정보를_조회한다() throws Exception {
		User user = saveEmailUser("홍길동");

		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(user.getId()))
			.andExpect(jsonPath("$.email").value(user.getEmail()))
			.andExpect(jsonPath("$.nickname").value(user.getNickname()))
			.andExpect(jsonPath("$.provider").value("EMAIL"))
			.andExpect(jsonPath("$.onboardingCompleted").value(false))
			.andExpect(jsonPath("$.timezone").value("Asia/Seoul"));
	}

	@Autowired
	UserStreakRepository streakRepository;
	@Autowired
	org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
	@Autowired
	jakarta.persistence.EntityManager entityManager;

	// 스트릭 행을 지정한 값으로 만든다 (온보딩이 만드는 행과 같다)
	private void saveStreak(User user, int current, int longest, java.time.LocalDate last) {
		streakRepository.saveAndFlush(UserStreak.builder().userId(user.getId()).build());
		jdbcTemplate.update("update user_streaks set current_streak = ?, longest_streak = ?, last_learned_date = ? where user_id = ?",
			current, longest, last == null ? null : java.sql.Date.valueOf(last), user.getId());
		entityManager.clear();
	}

	private java.time.LocalDate today() {
		return java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
	}

	@Test
	void 스트릭_행이_없으면_모두_0으로_내려간다() throws Exception {
		User user = saveEmailUser("스트릭없음");

		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.streak.current").value(0))
			.andExpect(jsonPath("$.streak.longest").value(0))
			.andExpect(jsonPath("$.streak.learnedToday").value(false));
	}

	@Test
	void 오늘_학습했으면_연속과_learnedToday가_보인다() throws Exception {
		User user = saveEmailUser("오늘학습");
		saveStreak(user, 4, 6, today());

		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(jsonPath("$.streak.current").value(4))
			.andExpect(jsonPath("$.streak.longest").value(6))
			.andExpect(jsonPath("$.streak.learnedToday").value(true));
	}

	@Test
	void 어제까지_학습했으면_연속은_유지되고_learnedToday는_false다() throws Exception {
		User user = saveEmailUser("어제학습");
		saveStreak(user, 5, 5, today().minusDays(1));

		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(jsonPath("$.streak.current").value(5))
			.andExpect(jsonPath("$.streak.longest").value(5))
			.andExpect(jsonPath("$.streak.learnedToday").value(false));
	}

	@Test
	void 하루_넘게_쉬었으면_현재_연속은_0으로_보이고_최장_기록은_남는다() throws Exception {
		User user = saveEmailUser("쉬었음");
		saveStreak(user, 5, 7, today().minusDays(2));

		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(jsonPath("$.streak.current").value(0))
			.andExpect(jsonPath("$.streak.longest").value(7))
			.andExpect(jsonPath("$.streak.learnedToday").value(false));
		// 보여 줄 때만 0으로 보고 저장된 값은 그대로다
		assertThat(jdbcTemplate.queryForObject("select current_streak from user_streaks where user_id = ?", Integer.class, user.getId()))
			.isEqualTo(5);
	}

	@Test
	void 내부_값은_응답에_노출하지_않는다() throws Exception {
		User user = saveEmailUser("홍길동");

		MvcResult result = mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk()).andReturn();

		String body = result.getResponse().getContentAsString();
		assertThat(body).doesNotContain("password", "bcrypt", "providerId", "deletedAt", "createdAt");
	}

	@Test
	void Google로_가입한_사용자도_조회할_수_있다() throws Exception {
		String email = "google-" + UUID.randomUUID() + "@gmail.com";
		String unique = TestNicknames.unique("지호");
		AuthResult login = socialAuthService.loginOrSignup(new GoogleOAuth2UserInfo(Map.of(
			"sub", "g-" + UUID.randomUUID(), "email", email, "email_verified", true, "name", "홍 " + unique)));

		MvcResult result = mockMvc.perform(get("/users/me")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + login.accessToken()))
			.andExpect(status().isOk()).andReturn();

		String body = result.getResponse().getContentAsString();
		assertThat((String) JsonPath.read(body, "$.provider")).isEqualTo("GOOGLE");
		assertThat((String) JsonPath.read(body, "$.email")).isEqualTo(email);
		assertThat((String) JsonPath.read(body, "$.nickname")).isEqualTo("홍" + unique);
		assertThat((Boolean) JsonPath.read(body, "$.onboardingCompleted")).isFalse();
	}

	@Test
	void 토큰의_주인_정보만_조회된다() throws Exception {
		User first = saveEmailUser("첫번째");
		User second = saveEmailUser("두번째");

		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(first)))
			.andExpect(jsonPath("$.nickname").value(first.getNickname()));
		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(second)))
			.andExpect(jsonPath("$.nickname").value(second.getNickname()));
	}

	@Test
	void 토큰이_없으면_UNAUTHORIZED다() throws Exception {
		mockMvc.perform(get("/users/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
	}

	@Test
	void 잘못된_토큰은_TOKEN_INVALID다() throws Exception {
		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer garbage"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
	}

	@Test
	void 리프레시_토큰으로는_조회할_수_없다() throws Exception {
		User user = saveEmailUser("홍길동");
		String refreshToken = jwtProvider.createRefreshToken(user.getId()).token();

		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshToken))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
	}

	@Test
	void 탈퇴한_계정의_토큰은_유효해도_TOKEN_INVALID다() throws Exception {
		User user = saveEmailUser("탈퇴예정");
		String token = bearer(user);
		user.softDelete();
		userRepository.saveAndFlush(user);

		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
	}
}
