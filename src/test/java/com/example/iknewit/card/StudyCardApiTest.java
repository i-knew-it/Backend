package com.example.iknewit.card;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerCompletionService;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.answer.FeedbackStatus;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserStreak;
import com.example.iknewit.user.UserStreakRepository;
import com.jayway.jsonpath.JsonPath;
import com.github.f4b6a3.ulid.UlidCreator;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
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

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
// (학습 완료가 커밋되지 않으므로 커밋 뒤에 도는 노트 생성도 일어나지 않는다)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StudyCardApiTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserStreakRepository streakRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	AnswerCompletionService completionService;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;

	private LocalDate today() {
		return LocalDate.now(ZoneId.of("Asia/Seoul"));
	}

	private User saveUser() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("card-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("카드")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		streakRepository.saveAndFlush(UserStreak.builder().userId(user.getId()).build());
		return user;
	}

	private Question saveQuestion(String conceptTag) {
		return questionRepository.saveAndFlush(Question.builder()
			.conceptTag(conceptTag).difficulty(LevelType.ELEMENTARY).source(QuestionSource.PRESET)
			.content("카드 질문 " + UUID.randomUUID())
			.evaluationCriteria(Map.of(
				"mustInclude", List.of("프로세스는 독립된 메모리 공간을 가짐", "스레드는 힙을 공유"),
				"shouldInclude", List.of("전환 비용 차이")))
			.build());
	}

	// 피드백이 COMPLETED인 답변과 피드백 항목. judgments는 "판정:이유" 형식
	private Answer saveAnswer(User user, Question question, LocalDate date, String... judgments) {
		Answer answer = answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(date).build());
		entityManager.flush();
		jdbcTemplate.update("update answers set feedback_status = ?::feedback_status where id = ?",
			FeedbackStatus.COMPLETED.name(), answer.getId());
		for (String judgment : judgments) {
			String[] parts = judgment.split(":", 2);
			String target = parts[0].equals("CORRECT") || parts[0].equals("WRONG") ? "답변 일부" : null;
			jdbcTemplate.update("insert into answer_feedback_items (id, answer_id, judgment, target_text, reason) "
					+ "values (?, ?, ?::judgment_type, ?, ?)",
				UlidCreator.getMonotonicUlid().toString(), answer.getId(), parts[0], target, parts[1]);
		}
		entityManager.clear();
		return answer;
	}

	private String token(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions complete(User user, Answer answer) throws Exception {
		return mockMvc.perform(post("/answers/" + answer.getId() + "/complete")
			.header(HttpHeaders.AUTHORIZATION, token(user)));
	}

	private ResultActions cards(User user, String query) throws Exception {
		return mockMvc.perform(get("/cards" + query).header(HttpHeaders.AUTHORIZATION, token(user)));
	}

	private ResultActions changeStatus(User user, String cardId, String body) throws Exception {
		return mockMvc.perform(patch("/cards/" + cardId + "/status").header(HttpHeaders.AUTHORIZATION, token(user))
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private String cardIdOf(User user, Question question) {
		return jdbcTemplate.queryForObject("select id from study_cards where user_id = ? and question_id = ?",
			String.class, user.getId(), question.getId());
	}

	private int cardCount(User user) {
		return jdbcTemplate.queryForObject("select count(*) from study_cards where user_id = ?", Integer.class,
			user.getId());
	}

	// 정렬 확인용으로 카드의 학습 시각·상태를 직접 맞춘다
	private void setCard(String cardId, String reviewStatus, Instant studiedAt, boolean hasMistakes) {
		entityManager.flush();
		jdbcTemplate.update("update study_cards set review_status = ?::review_status, last_studied_at = ?, "
				+ "last_error_at = ? where id = ?",
			reviewStatus, Timestamp.from(studiedAt), hasMistakes ? Timestamp.from(studiedAt) : null, cardId);
		entityManager.clear();
	}

	@Test
	void 학습을_완료하면_카드가_생기고_질문_핵심답변_피드백이_조합된다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion("OS");
		Answer answer = saveAnswer(user, question, today(),
			"CORRECT:독립된 메모리 공간을 정확히 설명함", "MISSING:스레드의 힙 공유를 빠뜨림",
			"WRONG:스레드가 더 무겁다고 설명함", "UNCERTAIN:판단하기 어려운 부분");

		complete(user, answer).andExpect(status().isOk());

		cards(user, "")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items", hasSize(1)))
			.andExpect(jsonPath("$.items[0].cardId").value(cardIdOf(user, question)))
			.andExpect(jsonPath("$.items[0].questionId").value(question.getId()))
			.andExpect(jsonPath("$.items[0].answerId").value(answer.getId()))
			.andExpect(jsonPath("$.items[0].conceptTag").value("OS"))
			.andExpect(jsonPath("$.items[0].difficulty").value("ELEMENTARY"))
			.andExpect(jsonPath("$.items[0].question").value(question.getContent()))
			.andExpect(jsonPath("$.items[0].answeredDate").value(today().toString()))
			.andExpect(jsonPath("$.items[0].reviewStatus").value("DEFAULT"))
			.andExpect(jsonPath("$.items[0].hasMistakes").value(true))
			.andExpect(jsonPath("$.items[0].keyPoints", contains("프로세스는 독립된 메모리 공간을 가짐", "스레드는 힙을 공유")))
			.andExpect(jsonPath("$.items[0].correct", hasSize(1)))
			.andExpect(jsonPath("$.items[0].correct[0].reason").value("독립된 메모리 공간을 정확히 설명함"))
			// 판단 보류는 오답으로 보지 않아 싣지 않는다
			.andExpect(jsonPath("$.items[0].mistakes", hasSize(2)))
			.andExpect(jsonPath("$.items[0].mistakes[0].judgment").value("MISSING"))
			.andExpect(jsonPath("$.items[0].mistakes[1].judgment").value("WRONG"))
			.andExpect(jsonPath("$.nextCursor").doesNotExist());
	}

	@Test
	void 다_맞은_답변도_카드가_된다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user, saveQuestion("DB"), today(), "CORRECT:잘 설명함", "UNCERTAIN:애매함");

		complete(user, answer).andExpect(status().isOk());

		cards(user, "")
			.andExpect(jsonPath("$.items", hasSize(1)))
			.andExpect(jsonPath("$.items[0].hasMistakes").value(false))
			.andExpect(jsonPath("$.items[0].mistakes", hasSize(0)));
	}

	@Test
	void 학습을_완료하지_않은_답변은_카드가_되지_않고_완료를_다시_눌러도_카드는_한_장이다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion("OS");
		Answer answer = saveAnswer(user, question, today(), "MISSING:빠뜨림");

		cards(user, "").andExpect(jsonPath("$.items", hasSize(0)));
		complete(user, answer).andExpect(status().isOk());
		complete(user, answer).andExpect(status().isOk());

		assertThat(cardCount(user)).isEqualTo(1);
	}

	@Test
	void 같은_질문을_다시_풀면_카드를_최신_답변으로_갱신하고_틀렸으면_이해했어요를_되돌린다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion("OS");
		Answer first = saveAnswer(user, question, today().minusDays(31), "CORRECT:잘 설명함");
		complete(user, first).andExpect(status().isOk());
		String cardId = cardIdOf(user, question);
		changeStatus(user, cardId, "{\"status\":\"UNDERSTOOD\"}").andExpect(status().isOk());

		Answer second = saveAnswer(user, question, today(), "MISSING:이번엔 빠뜨림");
		complete(user, second).andExpect(status().isOk());

		assertThat(cardCount(user)).isEqualTo(1);
		cards(user, "")
			.andExpect(jsonPath("$.items[0].cardId").value(cardId))
			.andExpect(jsonPath("$.items[0].answerId").value(second.getId()))
			.andExpect(jsonPath("$.items[0].answeredDate").value(today().toString()))
			.andExpect(jsonPath("$.items[0].reviewStatus").value("DEFAULT"))
			.andExpect(jsonPath("$.items[0].hasMistakes").value(true))
			.andExpect(jsonPath("$.items[0].mistakes[0].reason").value("이번엔 빠뜨림"));
	}

	@Test
	void 다시_풀어서_다_맞으면_상태는_그대로이고_다시보기도_유지된다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion("OS");
		complete(user, saveAnswer(user, question, today().minusDays(31), "MISSING:빠뜨림")).andExpect(status().isOk());
		String cardId = cardIdOf(user, question);
		changeStatus(user, cardId, "{\"status\":\"REVIEW_AGAIN\"}").andExpect(status().isOk());

		complete(user, saveAnswer(user, question, today(), "MISSING:또 빠뜨림")).andExpect(status().isOk());

		cards(user, "")
			.andExpect(jsonPath("$.items[0].reviewStatus").value("REVIEW_AGAIN"))
			.andExpect(jsonPath("$.items[0].hasMistakes").value(true));
	}

	@Test
	void 이탈_자동_완료도_카드를_만든다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion("Java");
		Answer answer = saveAnswer(user, question, today(), "CORRECT:잘 설명함");
		jdbcTemplate.update("update answers set feedback_viewed_at = ? where id = ?",
			Timestamp.from(Instant.now().minus(1, ChronoUnit.HOURS)), answer.getId());

		assertThat(completionService.autoComplete(user.getId(), answer.getId(),
			Instant.now().minus(30, ChronoUnit.MINUTES))).isTrue();

		assertThat(cardIdOf(user, question)).isNotNull();
	}

	@Test
	void 다시보기_틀린카드_최근순_다맞은카드_이해했어요_순서로_커서를_따라_끝까지_읽는다() throws Exception {
		User user = saveUser();
		Instant base = Instant.parse("2026-12-01T00:00:00Z");
		List<String> expected = new ArrayList<>();
		// 만든 순서와 다르게 정렬되도록 섞어서 만든다
		String understood = createCard(user, "UNDERSTOOD", base.plusSeconds(500), true);
		String correctOld = createCard(user, "DEFAULT", base.plusSeconds(100), false);
		String mistakeOld = createCard(user, "DEFAULT", base.plusSeconds(200), true);
		String reviewAgain = createCard(user, "REVIEW_AGAIN", base.plusSeconds(50), false);
		String mistakeNew = createCard(user, "DEFAULT", base.plusSeconds(400), true);
		String correctNew = createCard(user, "DEFAULT", base.plusSeconds(300), false);
		expected.addAll(List.of(reviewAgain, mistakeNew, mistakeOld, correctNew, correctOld, understood));

		List<String> actual = new ArrayList<>();
		String cursor = null;
		do {
			String query = "?limit=2" + (cursor == null ? "" : "&cursor=" + cursor);
			String body = cards(user, query).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
			List<String> ids = JsonPath.read(body, "$.items[*].cardId");
			actual.addAll(ids);
			cursor = JsonPath.read(body, "$.nextCursor");
		} while (cursor != null);

		assertThat(actual).containsExactlyElementsOf(expected);
	}

	@Test
	void 다음_페이지를_읽기_전에_커서의_카드_상태를_바꿔도_남은_카드를_건너뛰지_않는다() throws Exception {
		User user = saveUser();
		Instant base = Instant.parse("2026-12-01T00:00:00Z");
		String a = createCard(user, "DEFAULT", base.plusSeconds(300), false);
		String b = createCard(user, "DEFAULT", base.plusSeconds(200), false);
		String c = createCard(user, "DEFAULT", base.plusSeconds(100), false);

		String first = cards(user, "?limit=1").andExpect(jsonPath("$.items[0].cardId").value(a))
			.andReturn().getResponse().getContentAsString();
		String cursor = JsonPath.read(first, "$.nextCursor");
		// 커서가 가리키는 카드를 이해했어요로 옮긴다(정렬 묶음이 2 → 3으로 바뀜)
		changeStatus(user, a, "{\"status\":\"UNDERSTOOD\"}").andExpect(status().isOk());

		// 커서는 발급 당시 위치를 담고 있어 B·C를 이어서 읽고, 옮겨 간 A는 뒤에 나온다
		cards(user, "?limit=10&cursor=" + cursor)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[*].cardId", contains(b, c, a)));
	}

	// 학습 완료로 카드를 만든 뒤 정렬 조건(상태·학습 시각·오류 여부)을 맞춘다
	private String createCard(User user, String reviewStatus, Instant studiedAt, boolean hasMistakes) throws Exception {
		Question question = saveQuestion("OS");
		LocalDate date = today().minusDays(cardCount(user));
		complete(user, saveAnswer(user, question, date, "CORRECT:잘 설명함")).andExpect(status().isOk());
		String cardId = cardIdOf(user, question);
		setCard(cardId, reviewStatus, studiedAt, hasMistakes);
		return cardId;
	}

	@Test
	void 분야로_거를_수_있다() throws Exception {
		User user = saveUser();
		complete(user, saveAnswer(user, saveQuestion("OS"), today(), "CORRECT:잘 설명함")).andExpect(status().isOk());
		complete(user, saveAnswer(user, saveQuestion("DB"), today().minusDays(1), "CORRECT:잘 설명함"))
			.andExpect(status().isOk());

		cards(user, "?conceptTag=DB")
			.andExpect(jsonPath("$.items", hasSize(1)))
			.andExpect(jsonPath("$.items[0].conceptTag").value("DB"));
	}

	@Test
	void 잘못된_파라미터는_400이다() throws Exception {
		User user = saveUser();

		cards(user, "?conceptTag=db").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		cards(user, "?limit=0").andExpect(status().isBadRequest());
		cards(user, "?limit=51").andExpect(status().isBadRequest());
		cards(user, "?cursor=not-a-ulid").andExpect(status().isBadRequest());
		cards(user, "?cursor=" + UlidCreator.getMonotonicUlid()).andExpect(status().isBadRequest());
		// 형식은 맞지만 날짜가 DB가 다룰 수 없는 범위인 커서도 500이 아니라 400이다(PR #83 2차 리뷰)
		for (String time : List.of("+300000-01-01T00:00:00Z", "-300000-01-01T00:00:00Z")) {
			String raw = "2|" + time + "|" + UlidCreator.getMonotonicUlid();
			String cursor = java.util.Base64.getUrlEncoder().withoutPadding()
				.encodeToString(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
			cards(user, "?cursor=" + cursor).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		}
	}

	@Test
	void 카드_상태를_바꾸면_바뀐_카드를_돌려준다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion("OS");
		complete(user, saveAnswer(user, question, today(), "CORRECT:잘 설명함")).andExpect(status().isOk());
		String cardId = cardIdOf(user, question);

		changeStatus(user, cardId, "{\"status\":\"REVIEW_AGAIN\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.cardId").value(cardId))
			.andExpect(jsonPath("$.reviewStatus").value("REVIEW_AGAIN"))
			.andExpect(jsonPath("$.keyPoints", hasSize(2)));
		changeStatus(user, cardId, "{\"status\":\"DEFAULT\"}")
			.andExpect(jsonPath("$.reviewStatus").value("DEFAULT"));

		for (String body : List.of("{\"status\":\"understood\"}", "{\"status\":\"DONE\"}", "{}")) {
			changeStatus(user, cardId, body).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		}
	}

	@Test
	void 남의_카드나_없는_카드는_403이고_남의_카드는_목록에_보이지_않는다() throws Exception {
		User owner = saveUser();
		User other = saveUser();
		Question question = saveQuestion("OS");
		complete(owner, saveAnswer(owner, question, today(), "CORRECT:잘 설명함")).andExpect(status().isOk());
		String cardId = cardIdOf(owner, question);

		changeStatus(other, cardId, "{\"status\":\"UNDERSTOOD\"}").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		changeStatus(other, UlidCreator.getMonotonicUlid().toString(), "{\"status\":\"UNDERSTOOD\"}")
			.andExpect(status().isForbidden());
		changeStatus(other, "not-a-ulid", "{\"status\":\"UNDERSTOOD\"}").andExpect(status().isForbidden());
		cards(other, "").andExpect(jsonPath("$.items", hasSize(0)));
		cards(other, "?cursor=" + cardId).andExpect(status().isBadRequest());
	}

	@Test
	void 탈퇴한_계정은_401이다() throws Exception {
		User user = saveUser();
		entityManager.flush();
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
		entityManager.clear();

		cards(user, "").andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
	}
}
