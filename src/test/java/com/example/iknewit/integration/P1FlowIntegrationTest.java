package com.example.iknewit.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.ai.AiFeedbackService;
import com.example.iknewit.ai.AiNoteService;
import com.example.iknewit.ai.FeedbackItem;
import com.example.iknewit.ai.FeedbackResult;
import com.example.iknewit.ai.NoteResult;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.Judgment;
import com.example.iknewit.auth.emailcode.EmailCodePurpose;
import com.example.iknewit.auth.emailcode.EmailCodeRequested;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.storage.ObjectStorage;
import com.example.iknewit.storage.ObjectStorage.StoredObject;
import com.example.iknewit.user.AccountDeletionPolicy;
import com.example.iknewit.user.AccountPurgeService;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * P1 통합 테스트: 사용자 한 명이 실제 순서대로 하루를 보낸다.
 * 이메일 인증·가입 → 온보딩 → 오늘의 질문 → 답변·AI 피드백 → 학습 완료·스트릭 → 노트(비동기) → 학습 기록(캘린더·목록) →
 * 스터디 카드 → 마이페이지(통계·잔디·노트 내보내기·닉네임·비밀번호·프로필 이미지) → 탈퇴 → 복구 → 다시 탈퇴 → 완전 삭제.
 * 기능별 테스트와 달리 API를 이어 붙여 앞 단계의 결과가 다음 단계에 제대로 이어지는지 본다.
 *
 * 비동기 피드백 분석·노트 생성이 실제로 돌아야 해서 테스트 트랜잭션 없이 모든 요청이 커밋된다. 외부 호출만 가짜로 바꾼다
 * (AI 피드백·노트, 파일 저장소, 메일). 끝에서 완전 삭제가 사용자·답변을 참조하는 모든 테이블을 비우는지 DB 스키마를 훑어
 * 확인하고(새 테이블을 삭제 목록에 빠뜨리면 여기서 걸린다), 테스트가 중간에 실패해도 정리에서 같은 완전 삭제로 지운다.
 * 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest(properties = "auth.rate-limit.ip-max-per-minute=100000")
@AutoConfigureMockMvc
@RecordApplicationEvents
class P1FlowIntegrationTest {

	private static final String PASSWORD = "Password123!";
	private static final String NEW_PASSWORD = "NewPassword456!";
	private static final String ANSWER = "프로세스는 독립된 메모리 공간을 가지고 스레드는 프로세스의 메모리를 공유한다";
	private static final String NOTE = "## 프로세스와 스레드\n- 프로세스는 독립된 메모리 공간을 가진다";
	// 완전 삭제 뒤에도 남기는 테이블: 비용 로그는 답변 id를 소프트 참조로만 들고 있다
	private static final List<String> KEPT_AFTER_PURGE = List.of("ai_usage_logs");

	@Autowired
	MockMvc mockMvc;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	ApplicationEvents events;
	@Autowired
	AccountPurgeService purgeService;
	@Autowired
	AccountDeletionPolicy deletionPolicy;
	@MockitoBean
	AiFeedbackService aiFeedbackService;
	@MockitoBean
	AiNoteService aiNoteService;
	@MockitoBean
	ObjectStorage storage;
	@MockitoBean
	JavaMailSender mailSender;

	private final String email = "p1-" + UUID.randomUUID() + "@example.com";
	private final List<String> answerIds = new ArrayList<>();
	private String userId;

	@BeforeEach
	void fakeExternalCalls() throws Exception {
		// 맞음 1개 + 빠뜨림 1개: 카드에 "틀린 부분"이 생기고 정답률이 0.5가 된다
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenReturn(new FeedbackResult(List.of(
			new FeedbackItem(Judgment.CORRECT, "독립된 메모리 공간", "프로세스의 메모리 분리를 정확히 설명했습니다."),
			new FeedbackItem(Judgment.MISSING, null, "컨텍스트 스위칭 비용 차이를 빠뜨렸습니다.")),
			new TokenUsage(800, 120)));
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE, new TokenUsage(900, 600)));
		when(storage.enabled()).thenReturn(true);
		when(storage.presignUpload(anyString(), anyString(), anyLong(), any()))
			.thenReturn(new URI("http://storage.test/upload").toURL());
		when(storage.presignRead(anyString(), any())).thenReturn(new URI("http://storage.test/read").toURL());
		when(storage.head(anyString())).thenReturn(java.util.Optional.of(new StoredObject(1000, "image/png")));
	}

	@AfterEach
	void cleanUp() throws InterruptedException {
		// 진행 중이던 비동기 작업(노트 생성 등)이 끝나기를 기다린 뒤 지운다
		Thread.sleep(500);
		for (String id : jdbcTemplate.queryForList("select id from users where email = ?", String.class, email)) {
			jdbcTemplate.update("update users set deleted_at = '2000-01-01T00:00:00Z' where id = ?", id);
			purgeService.purge(id, deletionPolicy.cutoff(Instant.now()));
		}
		for (String answerId : answerIds) {
			jdbcTemplate.update("delete from ai_usage_logs where answer_id = ?", answerId);
		}
		jdbcTemplate.update("delete from email_codes where email = ?", email);
	}

	@Test
	void 가입부터_학습_마이페이지_탈퇴_복구_완전_삭제까지_한_사용자의_흐름이_이어진다() throws Exception {
		// ---------- 1. 이메일 인증 → 가입 ----------
		mockMvc.perform(json(post("/auth/verify-email/code"), "{\"email\":\"" + email + "\"}"))
			.andExpect(status().isNoContent());
		String verificationToken = read(mockMvc.perform(json(post("/auth/verify-email"),
				"{\"email\":\"" + email + "\",\"code\":\"" + signupCode() + "\"}"))
			.andExpect(status().isOk()), "$.verificationToken");
		ResultActions signedUp = mockMvc.perform(json(post("/auth/signup"),
				"{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\",\"passwordConfirm\":\"" + PASSWORD
					+ "\",\"nickname\":\"" + TestNicknames.unique("통합") + "\",\"verificationToken\":\"" + verificationToken
					+ "\"}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.user.onboardingCompleted").value(false));
		userId = read(signedUp, "$.user.id");
		String token = read(signedUp, "$.accessToken");
		// 비동기 작업을 기다리는 람다에서 쓰는 토큰(token은 비밀번호 변경·복구 때 바뀐다)
		final String learnerToken = token;

		// ---------- 2. 온보딩 전에는 오늘의 질문을 받을 수 없다 → 온보딩 ----------
		mockMvc.perform(auth(get("/questions/today"), token))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("ONBOARDING_REQUIRED"));
		mockMvc.perform(json(auth(post("/onboarding/complete"), token),
				"{\"fields\":[{\"conceptTag\":\"OS\",\"level\":\"BEGINNER\"}],\"notifyAt\":\"09:00\",\"timezone\":\"Asia/Seoul\"}"))
			.andExpect(status().is2xxSuccessful());
		mockMvc.perform(auth(get("/onboarding/status"), token)).andExpect(jsonPath("$.completed").value(true));

		// ---------- 3. 오늘의 질문 (하루 고정) ----------
		ResultActions today = mockMvc.perform(auth(get("/questions/today"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.conceptTag").value("OS"))
			.andExpect(jsonPath("$.answered").value(false));
		String questionId = read(today, "$.id");
		mockMvc.perform(auth(get("/questions/today"), token)).andExpect(jsonPath("$.id").value(questionId));

		// ---------- 4. 답변 제출 → 비동기 AI 피드백 ----------
		String answerId = read(mockMvc.perform(json(auth(post("/answers"), token),
				"{\"questionId\":\"" + questionId + "\",\"content\":\"" + ANSWER + "\"}"))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.feedbackStatus").value("PENDING")), "$.answerId");
		answerIds.add(answerId);
		mockMvc.perform(json(auth(post("/answers"), token),
				"{\"questionId\":\"" + questionId + "\",\"content\":\"" + ANSWER + "\"}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ALREADY_ANSWERED_TODAY"));
		waitFor("피드백 완료", () -> "COMPLETED".equals(read(mockMvc.perform(auth(get("/answers/" + answerId + "/feedback"), learnerToken)),
			"$.feedbackStatus")));
		mockMvc.perform(auth(get("/answers/" + answerId + "/feedback"), token))
			.andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.learningCompleted").value(false));
		mockMvc.perform(auth(get("/questions/today"), token))
			.andExpect(jsonPath("$.answered").value(true))
			.andExpect(jsonPath("$.answerId").value(answerId));

		// ---------- 5. 학습 완료 → 스트릭, 노트(비동기), 카드 ----------
		mockMvc.perform(auth(post("/answers/" + answerId + "/complete"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.streak.current").value(1))
			.andExpect(jsonPath("$.streak.learnedToday").value(true));
		// 다시 눌러도 같은 결과(멱등)
		mockMvc.perform(auth(post("/answers/" + answerId + "/complete"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.streak.current").value(1));
		waitFor("노트 생성", () -> "COMPLETED".equals(read(mockMvc.perform(auth(get("/notes/" + answerId), learnerToken)),
			"$.status")));
		mockMvc.perform(auth(get("/notes/" + answerId), token)).andExpect(jsonPath("$.content").value(NOTE));

		// ---------- 6. 학습 기록 ----------
		mockMvc.perform(auth(get("/history/calendar"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.days.length()").value(1))
			.andExpect(jsonPath("$.days[0].answerId").value(answerId));
		mockMvc.perform(auth(get("/history"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].answerId").value(answerId))
			.andExpect(jsonPath("$.items[0].learningCompleted").value(true))
			.andExpect(jsonPath("$.items[0].noteStatus").value("COMPLETED"))
			.andExpect(jsonPath("$.nextCursor").doesNotExist());

		// ---------- 7. 스터디 카드 ----------
		ResultActions cards = mockMvc.perform(auth(get("/cards"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].answerId").value(answerId))
			.andExpect(jsonPath("$.items[0].questionId").value(questionId))
			.andExpect(jsonPath("$.items[0].hasMistakes").value(true))
			.andExpect(jsonPath("$.items[0].correct.length()").value(1))
			.andExpect(jsonPath("$.items[0].mistakes.length()").value(1))
			.andExpect(jsonPath("$.items[0].reviewStatus").value("DEFAULT"));
		String cardId = read(cards, "$.items[0].cardId");
		mockMvc.perform(json(auth(patch("/cards/" + cardId + "/status"), token), "{\"status\":\"UNDERSTOOD\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reviewStatus").value("UNDERSTOOD"));

		// ---------- 8. 마이페이지: 통계·잔디·노트 내보내기 ----------
		mockMvc.perform(auth(get("/users/me/stats"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalLearnedDays").value(1))
			.andExpect(jsonPath("$.totalAnswers").value(1))
			.andExpect(jsonPath("$.streak.current").value(1))
			.andExpect(jsonPath("$.fields[0].conceptTag").value("OS"))
			.andExpect(jsonPath("$.fields[0].learnedCount").value(1))
			.andExpect(jsonPath("$.fields[0].accuracy").value(0.5))
			// 약한 분야는 3회 이상 학습한 분야만
			.andExpect(jsonPath("$.weakFields.length()").value(0));
		mockMvc.perform(auth(get("/users/me/stats/grass"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.days.length()").value(1))
			.andExpect(jsonPath("$.days[0].answerId").value(answerId));
		mockMvc.perform(auth(get("/notes/export"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.notes.length()").value(1))
			.andExpect(jsonPath("$.notes[0].answerId").value(answerId))
			.andExpect(jsonPath("$.notes[0].content").value(NOTE));

		// ---------- 9. 마이페이지: 닉네임·비밀번호 변경 ----------
		String newNickname = TestNicknames.unique("바뀐");
		mockMvc.perform(json(auth(patch("/users/me/profile"), token), "{\"nickname\":\"" + newNickname + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nickname").value(newNickname));
		token = read(mockMvc.perform(json(auth(patch("/users/me/password"), token),
				"{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + NEW_PASSWORD
					+ "\",\"newPasswordConfirm\":\"" + NEW_PASSWORD + "\"}"))
			.andExpect(status().isOk()), "$.accessToken");
		login(PASSWORD).andExpect(status().isUnauthorized());
		login(NEW_PASSWORD).andExpect(status().isOk());

		// ---------- 10. 마이페이지: 프로필 이미지 ----------
		String uploadKey = read(mockMvc.perform(json(auth(post("/users/me/profile-image/upload-url"), token),
				"{\"contentType\":\"image/png\",\"size\":1000}"))
			.andExpect(status().isOk()), "$.key");
		mockMvc.perform(json(auth(put("/users/me/profile-image"), token), "{\"key\":\"" + uploadKey + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.profileImageUrl").value("http://storage.test/read"));
		String imageKey = jdbcTemplate.queryForObject("select profile_image_key from users where id = ?", String.class,
			userId);
		assertThat(imageKey).startsWith("profile-images/" + userId + "/");

		// ---------- 11. 탈퇴 → 유예 중 로그인 안내 → 복구 ----------
		withdraw(token);
		mockMvc.perform(auth(get("/users/me"), token))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		login(NEW_PASSWORD)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ACCOUNT_PENDING_DELETION"));
		token = read(mockMvc.perform(json(post("/auth/account/restore"),
				"{\"email\":\"" + email + "\",\"password\":\"" + NEW_PASSWORD + "\"}"))
			.andExpect(status().isOk()), "$.accessToken");
		// 복구하면 학습 데이터가 그대로다
		mockMvc.perform(auth(get("/users/me"), token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nickname").value(newNickname));
		mockMvc.perform(auth(get("/history"), token)).andExpect(jsonPath("$.items[0].answerId").value(answerId));
		mockMvc.perform(auth(get("/cards"), token)).andExpect(jsonPath("$.items[0].reviewStatus").value("UNDERSTOOD"));

		// ---------- 12. 다시 탈퇴 → 유예가 끝나 완전 삭제 ----------
		withdraw(token);
		jdbcTemplate.update("update users set deleted_at = '2000-01-01T00:00:00Z' where id = ?", userId);
		assertThat(purgeService.purge(userId, deletionPolicy.cutoff(Instant.now()))).isTrue();

		assertNoRowsLeft();
		// 프로필 이미지 파일도 커밋 뒤에 지운다
		verify(storage).delete(imageKey);
		// 비용 로그는 남는다(피드백·노트)
		assertThat(jdbcTemplate.queryForObject("select count(*) from ai_usage_logs where answer_id = ?", Integer.class,
			answerId)).isEqualTo(2);
	}

	// 사용자·답변을 가리키는 컬럼이 있는 모든 테이블을 스키마에서 찾아, 그 사용자·답변의 행이 하나도 남지 않았는지 본다
	private void assertNoRowsLeft() {
		assertThat(jdbcTemplate.queryForObject("select count(*) from users where id = ?", Integer.class, userId))
			.isZero();
		List<String> userTables = columnTables("user_id");
		List<String> answerTables = columnTables("answer_id");
		assertThat(userTables).as("user_id를 가진 테이블").contains("answers", "study_cards", "user_levels");
		for (String table : userTables) {
			assertThat(jdbcTemplate.queryForObject("select count(*) from " + table + " where user_id = ?", Integer.class,
				userId)).as(table + "에 남은 사용자 행").isZero();
		}
		for (String table : answerTables) {
			if (KEPT_AFTER_PURGE.contains(table)) {
				continue;
			}
			for (String answerId : answerIds) {
				assertThat(jdbcTemplate.queryForObject("select count(*) from " + table + " where answer_id = ?",
					Integer.class, answerId)).as(table + "에 남은 답변 행").isZero();
			}
		}
	}

	private List<String> columnTables(String column) {
		return jdbcTemplate.queryForList("""
			select c.table_name from information_schema.columns c
			join information_schema.tables t on t.table_schema = c.table_schema and t.table_name = c.table_name
			where c.table_schema = current_schema() and c.column_name = ? and t.table_type = 'BASE TABLE'
			order by c.table_name""", String.class, column);
	}

	private void withdraw(String token) throws Exception {
		mockMvc.perform(json(auth(delete("/users/me"), token), "{\"password\":\"" + NEW_PASSWORD + "\"}"))
			.andExpect(status().isNoContent());
	}

	private ResultActions login(String password) throws Exception {
		return mockMvc.perform(json(post("/auth/login"), "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
	}

	private String signupCode() {
		List<EmailCodeRequested> sent = events.stream(EmailCodeRequested.class)
			.filter(event -> event.email().equals(email) && event.purpose() == EmailCodePurpose.SIGNUP).toList();
		assertThat(sent).as("발송된 가입 인증번호").isNotEmpty();
		return sent.get(sent.size() - 1).code();
	}

	private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String token) {
		return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private static String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

	// 조건이 될 때까지 최대 10초 기다린다(비동기 피드백 분석·노트 생성)
	private static void waitFor(String what, Callable<Boolean> condition) throws Exception {
		for (int i = 0; i < 100; i++) {
			if (condition.call()) {
				return;
			}
			Thread.sleep(100);
		}
		assertThat(condition.call()).as(what + "을 10초 안에 마치지 못함").isTrue();
	}
}
