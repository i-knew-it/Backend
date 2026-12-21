package com.example.iknewit.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 한다(DB_PASSWORD 또는 local 프로필). 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserSettingsApiTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserLevelRepository userLevelRepository;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("us-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("설정API")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	// 온보딩을 마친 사용자: 고른 분야·수준을 순서대로 저장하고 완료 표시를 한다
	private User onboardedUser(Map<String, LevelType> fields) {
		User user = saveUser();
		fields.forEach((tag, level) -> userLevelRepository.saveAndFlush(
			UserLevel.builder().userId(user.getId()).conceptTag(tag).level(level).build()));
		jdbcTemplate.update("update users set onboarding_completed = true where id = ?", user.getId());
		entityManager.clear();
		return user;
	}

	private static Map<String, LevelType> fields(Object... tagAndLevel) {
		Map<String, LevelType> result = new LinkedHashMap<>();
		for (int i = 0; i < tagAndLevel.length; i += 2) {
			result.put((String) tagAndLevel[i], (LevelType) tagAndLevel[i + 1]);
		}
		return result;
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions getSettings(User user) throws Exception {
		return mockMvc.perform(get("/users/me/settings").header(HttpHeaders.AUTHORIZATION, bearer(user)));
	}

	private ResultActions patchSettings(User user, String body) throws Exception {
		return mockMvc.perform(patch("/users/me/settings").header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	// DB에 저장된 분야 → 수준
	private Map<String, String> storedFields(User user) {
		Map<String, String> result = new LinkedHashMap<>();
		jdbcTemplate.query("select concept_tag, level::text from user_levels where user_id = ? order by id",
			rs -> {
				result.put(rs.getString(1), rs.getString(2));
			}, user.getId());
		return result;
	}

	// ---------- 조회 ----------

	@Test
	void 고른_분야와_수준을_고른_순서대로_준다() throws Exception {
		User user = onboardedUser(fields("Spring", LevelType.INTERMEDIATE, "OS", LevelType.BEGINNER));

		getSettings(user)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fields.length()").value(2))
			.andExpect(jsonPath("$.fields[0].conceptTag").value("Spring"))
			.andExpect(jsonPath("$.fields[0].level").value("INTERMEDIATE"))
			.andExpect(jsonPath("$.fields[1].conceptTag").value("OS"))
			.andExpect(jsonPath("$.fields[1].level").value("BEGINNER"));
	}

	// ---------- 변경 ----------

	@Test
	void 분야를_추가_제거하고_수준을_바꾼다() throws Exception {
		User user = onboardedUser(fields("OS", LevelType.BEGINNER, "Network", LevelType.BEGINNER, "Java", LevelType.ELEMENTARY));
		String osId = jdbcTemplate.queryForObject(
			"select id from user_levels where user_id = ? and concept_tag = 'OS'", String.class, user.getId());

		// OS는 수준만 변경, Network는 제거, Java는 그대로, DB는 추가
		patchSettings(user, """
			{"fields":[
			  {"conceptTag":"OS","level":"INTERMEDIATE"},
			  {"conceptTag":"Java","level":"ELEMENTARY"},
			  {"conceptTag":"DB","level":"BEGINNER"}]}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fields.length()").value(3))
			.andExpect(jsonPath("$.fields[0].conceptTag").value("OS"))
			.andExpect(jsonPath("$.fields[0].level").value("INTERMEDIATE"))
			.andExpect(jsonPath("$.fields[1].conceptTag").value("Java"))
			.andExpect(jsonPath("$.fields[2].conceptTag").value("DB"))
			.andExpect(jsonPath("$.fields[2].level").value("BEGINNER"));

		assertThat(storedFields(user)).containsExactly(
			Map.entry("OS", "INTERMEDIATE"), Map.entry("Java", "ELEMENTARY"), Map.entry("DB", "BEGINNER"));
		// 수준만 바꾼 분야는 지웠다 다시 넣지 않고 같은 행을 고친다
		assertThat(jdbcTemplate.queryForObject(
			"select id from user_levels where user_id = ? and concept_tag = 'OS'", String.class, user.getId()))
			.isEqualTo(osId);
	}

	@Test
	void 분야를_전부_다른_것으로_바꿀_수_있다() throws Exception {
		User user = onboardedUser(fields("OS", LevelType.BEGINNER));

		patchSettings(user, """
			{"fields":[{"conceptTag":"React","level":"ELEMENTARY"},{"conceptTag":"TypeScript","level":"BEGINNER"}]}""")
			.andExpect(status().isOk());

		assertThat(storedFields(user)).containsExactly(
			Map.entry("React", "ELEMENTARY"), Map.entry("TypeScript", "BEGINNER"));
	}

	@Test
	void 순서를_바꿔_보내도_기존_분야는_처음_고른_순서를_유지하고_새_분야는_뒤에_붙는다() throws Exception {
		User user = onboardedUser(fields("OS", LevelType.BEGINNER, "Java", LevelType.BEGINNER));

		// 요청 순서: Spring(새) → Java → React(새) → OS
		patchSettings(user, """
			{"fields":[
			  {"conceptTag":"Spring","level":"BEGINNER"},
			  {"conceptTag":"Java","level":"BEGINNER"},
			  {"conceptTag":"React","level":"BEGINNER"},
			  {"conceptTag":"OS","level":"BEGINNER"}]}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fields[0].conceptTag").value("OS"))
			.andExpect(jsonPath("$.fields[1].conceptTag").value("Java"))
			.andExpect(jsonPath("$.fields[2].conceptTag").value("Spring"))
			.andExpect(jsonPath("$.fields[3].conceptTag").value("React"));

		// 다시 조회해도 같은 순서다
		getSettings(user)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fields[0].conceptTag").value("OS"))
			.andExpect(jsonPath("$.fields[1].conceptTag").value("Java"))
			.andExpect(jsonPath("$.fields[2].conceptTag").value("Spring"))
			.andExpect(jsonPath("$.fields[3].conceptTag").value("React"));
	}

	@Test
	void fields를_보내지_않으면_아무것도_바꾸지_않는다() throws Exception {
		User user = onboardedUser(fields("OS", LevelType.BEGINNER, "DB", LevelType.INTERMEDIATE));

		patchSettings(user, "{}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fields.length()").value(2));

		assertThat(storedFields(user)).containsExactly(Map.entry("OS", "BEGINNER"), Map.entry("DB", "INTERMEDIATE"));
	}

	@Test
	void 같은_설정을_다시_보내도_그대로다() throws Exception {
		User user = onboardedUser(fields("OS", LevelType.BEGINNER));
		String body = """
			{"fields":[{"conceptTag":"OS","level":"BEGINNER"}]}""";

		patchSettings(user, body).andExpect(status().isOk());
		patchSettings(user, body).andExpect(status().isOk());

		assertThat(storedFields(user)).containsExactly(Map.entry("OS", "BEGINNER"));
	}

	@Test
	void 잘못된_분야_목록은_400이고_아무것도_바뀌지_않는다() throws Exception {
		User user = onboardedUser(fields("OS", LevelType.BEGINNER));
		List<String> invalid = List.of(
			"{\"fields\":[]}",
			"{\"fields\":[{\"conceptTag\":\"Kotlin\",\"level\":\"BEGINNER\"}]}",
			"{\"fields\":[{\"conceptTag\":\"OS\",\"level\":\"BEGINNER\"},{\"conceptTag\":\"OS\",\"level\":\"ELEMENTARY\"}]}",
			"{\"fields\":[{\"conceptTag\":\"OS\"}]}",
			"{\"fields\":[{\"level\":\"BEGINNER\"}]}",
			"{\"fields\":[{\"conceptTag\":\"OS\",\"level\":\"EXPERT\"}]}",
			"{\"fields\":[null]}");
		for (String body : invalid) {
			patchSettings(user, body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.error.message").isNotEmpty());
		}
		assertThat(storedFields(user)).containsExactly(Map.entry("OS", "BEGINNER"));
	}

	@Test
	void 설정을_바꿔도_이미_정해진_오늘의_질문은_그대로다() throws Exception {
		User user = onboardedUser(fields("OS", LevelType.BEGINNER));
		String before = mockMvc.perform(get("/questions/today").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

		patchSettings(user, """
			{"fields":[{"conceptTag":"Spring","level":"INTERMEDIATE"}]}""").andExpect(status().isOk());

		String after = mockMvc.perform(get("/questions/today").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat((String) JsonPath.read(after, "$.id")).isEqualTo(JsonPath.read(before, "$.id"));
	}

	// ---------- 접근 ----------

	@Test
	void 온보딩_전이면_403_ONBOARDING_REQUIRED이고_분야를_만들지_않는다() throws Exception {
		User user = saveUser();

		getSettings(user)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("ONBOARDING_REQUIRED"));
		patchSettings(user, """
			{"fields":[{"conceptTag":"OS","level":"BEGINNER"}]}""")
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("ONBOARDING_REQUIRED"));

		assertThat(storedFields(user)).isEmpty();
	}

	@Test
	void 토큰이_없으면_401이고_탈퇴한_계정은_TOKEN_INVALID다() throws Exception {
		User user = onboardedUser(fields("OS", LevelType.BEGINNER));

		mockMvc.perform(get("/users/me/settings")).andExpect(status().isUnauthorized());
		mockMvc.perform(patch("/users/me/settings").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());

		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
		entityManager.clear();
		getSettings(user)
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		patchSettings(user, """
			{"fields":[{"conceptTag":"DB","level":"BEGINNER"}]}""")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		assertThat(storedFields(user)).containsExactly(Map.entry("OS", "BEGINNER"));
	}
}
