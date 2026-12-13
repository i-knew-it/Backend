package com.example.iknewit.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.PasswordResetToken;
import com.example.iknewit.auth.PasswordResetTokenRepository;
import com.example.iknewit.auth.RefreshToken;
import com.example.iknewit.auth.RefreshTokenRepository;
import com.example.iknewit.auth.TokenHasher;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.TestNicknames;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 마이페이지 계정 수정(닉네임·비밀번호 변경). 트랜잭션 롤백이라 DB에 데이터가 남지 않는다.
// IP당 분당 제한에 걸리지 않도록 AccountDeletionApiTest와 같은 설정(컨텍스트 공유)을 쓴다
@SpringBootTest(properties = "auth.rate-limit.ip-max-per-minute=100000")
@AutoConfigureMockMvc
@Transactional
class AccountProfileApiTest {

	private static final String PASSWORD = "Password1!";
	private static final String NEW_PASSWORD = "NewPassword2@";

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	RefreshTokenRepository refreshTokenRepository;
	@Autowired
	PasswordResetTokenRepository resetTokenRepository;
	@Autowired
	PasswordEncoder passwordEncoder;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;

	private User emailUser(String nickname) {
		return userRepository.saveAndFlush(User.builder()
			.email("ap-" + UUID.randomUUID() + "@example.com").passwordHash(passwordEncoder.encode(PASSWORD))
			.nickname(nickname).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	private User googleUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("ap-g-" + UUID.randomUUID() + "@example.com")
			.nickname(TestNicknames.unique("구글")).provider(AuthProvider.GOOGLE).providerId(UUID.randomUUID().toString())
			.timezone("Asia/Seoul").build());
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions updateProfile(User user, String body) throws Exception {
		return mockMvc.perform(patch("/users/me/profile").header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions changePassword(User user, String current, String next, String confirm) throws Exception {
		return mockMvc.perform(patch("/users/me/password").header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\",\"newPasswordConfirm\":\"%s\"}"
				.formatted(current, next, confirm)));
	}

	private String nicknameBody(String nickname) {
		return "{\"nickname\":\"" + nickname + "\"}";
	}

	private String storedNickname(User user) {
		return jdbcTemplate.queryForObject("select nickname from users where id = ?", String.class, user.getId());
	}

	private int count(String sql, Object... args) {
		return jdbcTemplate.queryForObject(sql, Integer.class, args);
	}

	private void saveRefreshToken(User user) {
		refreshTokenRepository.saveAndFlush(RefreshToken.builder().userId(user.getId())
			.tokenHash(TokenHasher.sha256(UUID.randomUUID().toString()))
			.expiresAt(Instant.now().plusSeconds(3600)).build());
	}

	// ---------- 닉네임 변경 ----------

	@Test
	void 닉네임을_바꾸면_바뀐_내_정보를_돌려주고_내_정보에도_반영된다() throws Exception {
		User user = emailUser(TestNicknames.unique("변경전"));
		String next = TestNicknames.unique("변경후");

		updateProfile(user, nicknameBody(next))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(user.getId()))
			.andExpect(jsonPath("$.nickname").value(next))
			.andExpect(jsonPath("$.streak").exists());

		assertThat(storedNickname(user)).isEqualTo(next);
		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(jsonPath("$.nickname").value(next));
	}

	@Test
	void 대소문자만_바꾸는_것은_되고_지금과_같으면_그대로_200이다() throws Exception {
		String base = "nick" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
		User user = emailUser(base);

		updateProfile(user, nicknameBody(base.toUpperCase())).andExpect(status().isOk())
			.andExpect(jsonPath("$.nickname").value(base.toUpperCase()));
		updateProfile(user, nicknameBody(base.toUpperCase())).andExpect(status().isOk());

		assertThat(storedNickname(user)).isEqualTo(base.toUpperCase());
	}

	@Test
	void 다른_사람이_쓰는_닉네임은_대소문자가_달라도_409이고_닉네임은_그대로다() throws Exception {
		String taken = "taken" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
		emailUser(taken);
		String original = TestNicknames.unique("원래");
		User user = emailUser(original);

		updateProfile(user, nicknameBody(taken.toUpperCase()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("NICKNAME_ALREADY_EXISTS"));

		assertThat(storedNickname(user)).isEqualTo(original);
	}

	@Test
	void 탈퇴한_계정의_닉네임은_다시_쓸_수_있다() throws Exception {
		String released = TestNicknames.unique("탈퇴자");
		User withdrawn = emailUser(released);
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", withdrawn.getId());
		entityManager.clear();
		User user = emailUser(TestNicknames.unique("새주인"));

		updateProfile(user, nicknameBody(released)).andExpect(status().isOk());
	}

	@Test
	void 형식이_틀린_닉네임은_400이다() throws Exception {
		User user = emailUser(TestNicknames.unique("형식"));

		for (String body : new String[] {nicknameBody("a"), nicknameBody("공백 있음"), nicknameBody("a".repeat(21)), "{}"}) {
			updateProfile(user, body).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		}
	}

	@Test
	void 탈퇴한_계정은_401이다() throws Exception {
		User user = emailUser(TestNicknames.unique("탈퇴함"));
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
		entityManager.clear();

		updateProfile(user, nicknameBody(TestNicknames.unique("새"))).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		changePassword(user, PASSWORD, NEW_PASSWORD, NEW_PASSWORD).andExpect(status().isUnauthorized());
	}

	// ---------- 비밀번호 변경 ----------

	@Test
	void 비밀번호를_바꾸면_다른_기기는_로그아웃되고_이_기기는_새_토큰을_받는다() throws Exception {
		User user = emailUser(TestNicknames.unique("비번"));
		saveRefreshToken(user);
		saveRefreshToken(user);
		resetTokenRepository.saveAndFlush(PasswordResetToken.builder().userId(user.getId())
			.tokenHash(TokenHasher.sha256(UUID.randomUUID().toString())).expiresAt(Instant.now().plusSeconds(1800)).build());

		String body = changePassword(user, PASSWORD, NEW_PASSWORD, NEW_PASSWORD)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isNotEmpty())
			.andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("HttpOnly")))
			.andReturn().getResponse().getContentAsString();

		// 롤백 테스트라 요청의 트랜잭션이 커밋되지 않으므로, JDBC로 세기 전에 남은 쓰기(새 토큰 저장)를 DB에 반영한다
		entityManager.flush();
		// 기존 Refresh Token 2개는 지워지고 이 기기의 새 토큰 1개만 남는다. 재설정 링크도 무효
		assertThat(count("select count(*) from refresh_tokens where user_id = ?", user.getId())).isEqualTo(1);
		assertThat(count("select count(*) from password_reset_tokens where user_id = ?", user.getId())).isZero();
		String hash = jdbcTemplate.queryForObject("select password_hash from users where id = ?", String.class,
			user.getId());
		assertThat(passwordEncoder.matches(NEW_PASSWORD, hash)).isTrue();
		// 새 Access Token으로 그대로 쓸 수 있다
		String accessToken = JsonPath.read(body, "$.accessToken");
		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
			.andExpect(status().isOk());
		// 새 비밀번호로 로그인되고 옛 비밀번호로는 안 된다
		login(user.getEmail(), NEW_PASSWORD).andExpect(status().isOk());
		login(user.getEmail(), PASSWORD).andExpect(status().isUnauthorized());
	}

	private ResultActions login(String email, String password) throws Exception {
		return mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
	}

	@Test
	void 현재_비밀번호가_틀리면_400이고_5번_틀리면_429이며_비밀번호는_그대로다() throws Exception {
		User user = emailUser(TestNicknames.unique("오답"));

		for (int i = 0; i < 5; i++) {
			changePassword(user, "Wrong1234!", NEW_PASSWORD, NEW_PASSWORD)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_PASSWORD"));
		}
		changePassword(user, PASSWORD, NEW_PASSWORD, NEW_PASSWORD)
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists(HttpHeaders.RETRY_AFTER));

		String hash = jdbcTemplate.queryForObject("select password_hash from users where id = ?", String.class,
			user.getId());
		assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
	}

	@Test
	void 새_비밀번호_규칙_위반_확인_불일치_지금과_같은_비밀번호는_400이다() throws Exception {
		User user = emailUser(TestNicknames.unique("규칙"));

		changePassword(user, PASSWORD, "short", "short").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		changePassword(user, PASSWORD, NEW_PASSWORD, "Different3#").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		changePassword(user, PASSWORD, PASSWORD, PASSWORD).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
	}

	@Test
	void 비밀번호가_없는_구글_계정은_400이다() throws Exception {
		User user = googleUser();

		changePassword(user, PASSWORD, NEW_PASSWORD, NEW_PASSWORD).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
	}
}
