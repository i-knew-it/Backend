package com.example.iknewit.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.auth.RefreshToken;
import com.example.iknewit.auth.RefreshTokenRepository;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.note.LearningNote;
import com.example.iknewit.note.LearningNoteRepository;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 비밀번호로 확인하는 탈퇴·복구, 유예 중 로그인·가입, 완전 삭제. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다.
// 메일 인증번호가 필요한 흐름(구글 계정)은 코드를 별도 트랜잭션에서 확인해서 롤백 테스트로 만들 수 없어
// AccountCodeFlowTest가 실제로 커밋하며 검증한다.
// IP당 분당 제한에 걸리지 않도록 AuthControllerTest와 같은 설정(컨텍스트 공유)을 쓴다
@SpringBootTest(properties = "auth.rate-limit.ip-max-per-minute=100000")
@AutoConfigureMockMvc
@Transactional
class AccountDeletionApiTest {

	private static final String PASSWORD = "Password1!";

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	LearningNoteRepository noteRepository;
	@Autowired
	RefreshTokenRepository refreshTokenRepository;
	@Autowired
	AccountPurgeService purgeService;
	@Autowired
	AccountDeletionPolicy deletionPolicy;
	@Autowired
	PasswordEncoder passwordEncoder;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;

	private User emailUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("ad-" + UUID.randomUUID() + "@example.com").passwordHash(passwordEncoder.encode(PASSWORD))
			.nickname(TestNicknames.unique("탈퇴")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions deleteMe(User user, String body) throws Exception {
		return mockMvc.perform(delete("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions login(String email, String password) throws Exception {
		return mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
	}

	private ResultActions restore(String body) throws Exception {
		return mockMvc.perform(post("/auth/account/restore").contentType(MediaType.APPLICATION_JSON).content(body));
	}

	// 탈퇴 시각을 과거로 옮긴다(유예 기간 경과를 흉내)
	private void deletedAgo(User user, Duration ago) {
		jdbcTemplate.update("update users set deleted_at = ? where id = ?", Timestamp.from(Instant.now().minus(ago)),
			user.getId());
		entityManager.clear();
	}

	private Instant deletedAtOf(User user) {
		Timestamp value = jdbcTemplate.queryForObject("select deleted_at from users where id = ?", Timestamp.class,
			user.getId());
		return value == null ? null : value.toInstant();
	}

	private int count(String sql, Object... args) {
		return jdbcTemplate.queryForObject(sql, Integer.class, args);
	}

	// ---------- 탈퇴 ----------

	@Test
	void 비밀번호가_맞으면_탈퇴되고_로그인_토큰_알림_토큰이_지워지며_쿠키가_만료된다() throws Exception {
		User user = emailUser();
		refreshTokenRepository.saveAndFlush(RefreshToken.builder().userId(user.getId())
			.tokenHash(com.example.iknewit.auth.TokenHasher.sha256(UUID.randomUUID().toString()))
			.expiresAt(Instant.now().plusSeconds(3600)).build());
		jdbcTemplate.update("insert into user_fcm_tokens (id, user_id, token, created_at, updated_at) "
			+ "values (?, ?, ?, now(), now())", newId(), user.getId(), "fcm-" + UUID.randomUUID());

		deleteMe(user, "{\"password\":\"" + PASSWORD + "\"}")
			.andExpect(status().isNoContent())
			.andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));

		assertThat(deletedAtOf(user)).isNotNull();
		assertThat(count("select count(*) from refresh_tokens where user_id = ?", user.getId())).isZero();
		assertThat(count("select count(*) from user_fcm_tokens where user_id = ?", user.getId())).isZero();
		// 남은 Access Token으로는 아무것도 할 수 없다
		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
	}

	@Test
	void 비밀번호가_틀리거나_없으면_400이고_탈퇴되지_않는다() throws Exception {
		User user = emailUser();

		deleteMe(user, "{\"password\":\"Wrong1234!\"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_PASSWORD"));
		deleteMe(user, "{}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		// 비밀번호 계정은 인증번호로 탈퇴할 수 없다
		deleteMe(user, "{\"code\":\"123456\"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

		assertThat(deletedAtOf(user)).isNull();
	}

	@Test
	void 비밀번호_계정은_탈퇴_인증번호를_받을_수_없다() throws Exception {
		User user = emailUser();

		mockMvc.perform(post("/users/me/deletion-code").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		assertThat(count("select count(*) from email_codes where email = ?", user.getEmail())).isZero();
	}

	@Test
	void 토큰이_없으면_401이다() throws Exception {
		mockMvc.perform(delete("/users/me").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/users/me/deletion-code")).andExpect(status().isUnauthorized());
	}

	// ---------- 유예 중 로그인·가입 ----------

	@Test
	void 유예_중인_계정으로_로그인하면_비밀번호가_맞을_때만_409와_복구_기한을_알려준다() throws Exception {
		User user = emailUser();
		deleteMe(user, "{\"password\":\"" + PASSWORD + "\"}").andExpect(status().isNoContent());
		User deleted = userRepository.findById(user.getId()).orElseThrow();
		// 날짜만이 아니라 시각과 시간대까지 알려준다(날짜만 보면 그날 오후에 시도했다가 이미 지나 실패할 수 있다)
		String until = deletionPolicy.describeDeadline(deleted.getDeletedAt(), deleted.getTimezone());
		assertThat(until).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} \\(Asia/Seoul\\)");

		login(user.getEmail(), PASSWORD)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ACCOUNT_PENDING_DELETION"))
			.andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString(until)))
			.andExpect(jsonPath("$.accessToken").doesNotExist());
		// 비밀번호가 틀리면 없는 계정과 같은 401(유예 중인 계정이 있는지 드러나지 않는다)
		login(user.getEmail(), "Wrong1234!")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
	}

	@Test
	void 유예_중인_계정의_이메일로는_새로_가입할_수_없다() throws Exception {
		User user = emailUser();
		deleteMe(user, "{\"password\":\"" + PASSWORD + "\"}").andExpect(status().isNoContent());

		mockMvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"%s","password":"%s","passwordConfirm":"%s","nickname":"%s","verificationToken":"%s"}"""
				.formatted(user.getEmail(), PASSWORD, PASSWORD, TestNicknames.unique("재가입"),
					jwtProvider.createEmailVerificationToken(user.getEmail(), java.time.Duration.ofMinutes(30)))))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ACCOUNT_PENDING_DELETION"));
	}

	@Test
	void 유예가_끝난_계정은_로그인해도_유예_안내가_아니라_401이다() throws Exception {
		User user = emailUser();
		deleteMe(user, "{\"password\":\"" + PASSWORD + "\"}").andExpect(status().isNoContent());
		deletedAgo(user, Duration.ofDays(31));

		login(user.getEmail(), PASSWORD)
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
		restore("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), PASSWORD))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
	}

	// ---------- 복구 ----------

	@Test
	void 비밀번호로_복구하면_바로_로그인되고_다시_서비스를_쓸_수_있다() throws Exception {
		User user = emailUser();
		deleteMe(user, "{\"password\":\"" + PASSWORD + "\"}").andExpect(status().isNoContent());

		String body = restore("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), PASSWORD))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isNotEmpty())
			.andExpect(jsonPath("$.user.id").value(user.getId()))
			.andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("refreshToken=")))
			.andReturn().getResponse().getContentAsString();

		assertThat(deletedAtOf(user)).isNull();
		String accessToken = com.jayway.jsonpath.JsonPath.read(body, "$.accessToken");
		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
			.andExpect(status().isOk());
		login(user.getEmail(), PASSWORD).andExpect(status().isOk());
	}

	@Test
	void 복구_비밀번호가_틀리거나_유예_중인_계정이_없으면_401이다() throws Exception {
		User user = emailUser();
		deleteMe(user, "{\"password\":\"" + PASSWORD + "\"}").andExpect(status().isNoContent());

		restore("{\"email\":\"%s\",\"password\":\"Wrong1234!\"}".formatted(user.getEmail()))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
		restore("{\"email\":\"nobody-%s@example.com\",\"password\":\"%s\"}".formatted(UUID.randomUUID(), PASSWORD))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
		// 탈퇴하지 않은 활성 계정은 복구 대상이 아니다
		User active = emailUser();
		restore("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(active.getEmail(), PASSWORD))
			.andExpect(status().isUnauthorized());
		restore("{\"email\":\"%s\"}".formatted(user.getEmail()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		assertThat(deletedAtOf(user)).isNotNull();
	}

	@Test
	void 유예_중에_닉네임을_다른_사람이_가져갔으면_숫자를_붙여_복구한다() throws Exception {
		User user = emailUser();
		String nickname = user.getNickname();
		deleteMe(user, "{\"password\":\"" + PASSWORD + "\"}").andExpect(status().isNoContent());
		// 탈퇴한 계정의 닉네임은 다른 사람이 쓸 수 있다(활성 계정 안에서만 유일)
		userRepository.saveAndFlush(User.builder().email("taker-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x").nickname(nickname).provider(AuthProvider.EMAIL).build());

		restore("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), PASSWORD))
			.andExpect(status().isOk())
			// 원래 닉네임(20자를 넘지 않게 앞부분) 바로 뒤에 숫자 4자리가 붙는다
			.andExpect(jsonPath("$.user.nickname").value(org.hamcrest.Matchers.matchesPattern(
				java.util.regex.Pattern.quote(nickname.length() > 16 ? nickname.substring(0, 16) : nickname) + "\\d{4}")));
	}

	// ---------- 완전 삭제 ----------

	@Test
	void 유예가_끝난_계정은_학습_데이터까지_모두_지우고_비용_로그는_남긴다() throws Exception {
		User user = emailUser();
		Question question = questionRepository.saveAndFlush(Question.builder().conceptTag("OS")
			.difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET).content("삭제 질문 " + UUID.randomUUID())
			.evaluationCriteria(Map.of()).build());
		Answer answer = answerRepository.saveAndFlush(Answer.builder().userId(user.getId())
			.questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다").answeredDate(LocalDate.now()).build());
		noteRepository.saveAndFlush(LearningNote.builder().answerId(answer.getId()).userId(user.getId()).build());
		jdbcTemplate.update("insert into user_levels (id, user_id, concept_tag, level, created_at, updated_at) "
			+ "values (?, ?, 'OS', 'BEGINNER', now(), now())", newId(), user.getId());
		jdbcTemplate.update("insert into ai_usage_logs (id, answer_id, feature, prompt_tokens, completion_tokens, "
			+ "estimated_cost_usd, created_at) values (?, ?, 'FEEDBACK', 10, 20, 0.001, now())", newId(), answer.getId());
		deleteMe(user, "{\"password\":\"" + PASSWORD + "\"}").andExpect(status().isNoContent());

		Instant now = Instant.now();
		// 유예 중에는 지우지 않는다
		assertThat(purgeService.purge(user.getId(), deletionPolicy.cutoff(now))).isFalse();
		assertThat(count("select count(*) from users where id = ?", user.getId())).isOne();

		deletedAgo(user, Duration.ofDays(31));
		assertThat(purgeService.findTargets(deletionPolicy.cutoff(now), 100000))
			.extracting(UserRepository.PurgeTarget::getId).contains(user.getId());
		assertThat(purgeService.purge(user.getId(), deletionPolicy.cutoff(now))).isTrue();

		assertThat(count("select count(*) from users where id = ?", user.getId())).isZero();
		assertThat(count("select count(*) from answers where user_id = ?", user.getId())).isZero();
		assertThat(count("select count(*) from learning_notes where answer_id = ?", answer.getId())).isZero();
		assertThat(count("select count(*) from user_levels where user_id = ?", user.getId())).isZero();
		assertThat(count("select count(*) from ai_usage_logs where answer_id = ?", answer.getId())).isOne();
		// 지워진 계정은 복구할 수 없다
		restore("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), PASSWORD))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void 완전_삭제는_활성_계정과_유예_중인_계정을_건드리지_않는다() {
		User active = emailUser();
		User pending = emailUser();
		deletedAgo(pending, Duration.ofDays(29));
		Instant cutoff = deletionPolicy.cutoff(Instant.now());

		assertThat(purgeService.findTargets(cutoff, 100000)).extracting(UserRepository.PurgeTarget::getId)
			.doesNotContain(active.getId(), pending.getId());
		assertThat(purgeService.purge(active.getId(), cutoff)).isFalse();
		assertThat(purgeService.purge(pending.getId(), cutoff)).isFalse();
		assertThat(count("select count(*) from users where id in (?, ?)", active.getId(), pending.getId())).isEqualTo(2);
	}

	@Test
	void 완전_삭제_목록에_users와_answers를_참조하는_모든_테이블이_있다() {
		// 새 테이블이 users·answers를 참조하는데 목록에 없으면 그 계정의 완전 삭제가 외래키 위반으로 매일 실패한다
		List<String> referencingUsers = jdbcTemplate.queryForList("""
			select distinct tc.table_name from information_schema.table_constraints tc
			join information_schema.constraint_column_usage ccu on tc.constraint_name = ccu.constraint_name
			where tc.constraint_type = 'FOREIGN KEY' and ccu.table_name = 'users' and tc.table_name <> 'users'
			""", String.class);
		List<String> referencingAnswers = jdbcTemplate.queryForList("""
			select distinct tc.table_name from information_schema.table_constraints tc
			join information_schema.constraint_column_usage ccu on tc.constraint_name = ccu.constraint_name
			where tc.constraint_type = 'FOREIGN KEY' and ccu.table_name = 'answers'
			""", String.class);

		assertThat(referencingUsers).isNotEmpty();
		assertThat(AccountPurgeService.ANSWER_CHILD_TABLES).containsAll(referencingAnswers);
		List<String> purged = new java.util.ArrayList<>(AccountPurgeService.USER_CHILD_TABLES);
		purged.addAll(AccountPurgeService.ANSWER_CHILD_TABLES);
		assertThat(purged).containsAll(referencingUsers);
	}

	private static String newId() {
		return com.github.f4b6a3.ulid.UlidCreator.getMonotonicUlid().toString();
	}
}
