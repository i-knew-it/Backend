package com.example.iknewit.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.note.LearningNote;
import com.example.iknewit.note.LearningNoteRepository;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다.
// 사용자를 매번 새로 만들고 조회는 userId 범위라, DB에 남아 있는 다른 데이터와 섞이지 않는다
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HistoryApiTest {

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
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;

	private User saveUser(String timezone) {
		return userRepository.saveAndFlush(User.builder()
			.email("hi-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("기록API")).provider(AuthProvider.EMAIL).timezone(timezone).build());
	}

	private User saveUser() {
		return saveUser("Asia/Seoul");
	}

	// 제출만 한 답변(학습 미완료, 피드백 PENDING). 사용자당 하루 1건이라 날짜는 호출하는 쪽이 겹치지 않게 준다
	private Answer submit(User user, LocalDate date, String conceptTag) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(conceptTag).difficulty(LevelType.ELEMENTARY).source(QuestionSource.PRESET)
			.content("기록 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		return answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(date).build());
	}

	// 학습까지 완료한 답변(피드백 COMPLETED, 학습 상태 COMPLETED)
	private Answer complete(User user, LocalDate date, String conceptTag) {
		Answer answer = submit(user, date, conceptTag);
		jdbcTemplate.update("update answers set status = 'COMPLETED'::answer_status, "
			+ "feedback_status = 'COMPLETED'::feedback_status where id = ?", answer.getId());
		entityManager.clear();
		return answer;
	}

	private void delete(Answer answer) {
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", answer.getId());
		entityManager.clear();
	}

	private void saveNote(User user, Answer answer, String status) {
		noteRepository.saveAndFlush(LearningNote.builder().answerId(answer.getId()).userId(user.getId()).build());
		jdbcTemplate.update("update learning_notes set status = ?::note_status where answer_id = ?", status,
			answer.getId());
		entityManager.clear();
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions calendar(User user, String month) throws Exception {
		var request = get("/history/calendar").header(HttpHeaders.AUTHORIZATION, bearer(user));
		return mockMvc.perform(month == null ? request : request.param("month", month));
	}

	private ResultActions history(User user, Map<String, String> params) throws Exception {
		var request = get("/history").header(HttpHeaders.AUTHORIZATION, bearer(user));
		params.forEach(request::param);
		return mockMvc.perform(request);
	}

	private static LocalDate day(String date) {
		return LocalDate.parse(date);
	}

	// ---------- 캘린더 ----------

	@Test
	void 캘린더는_그_달에_학습을_완료한_날과_답변_id를_오름차순으로_준다() throws Exception {
		User user = saveUser();
		complete(user, day("2026-11-30"), "OS");          // 지난달
		Answer last = complete(user, day("2026-12-31"), "OS");
		Answer first = complete(user, day("2026-12-01"), "Network");
		submit(user, day("2026-12-15"), "OS");            // 제출만 함(미완료)
		delete(complete(user, day("2026-12-20"), "OS"));  // 완료했지만 삭제됨
		complete(user, day("2027-01-01"), "OS");          // 다음 달

		calendar(user, "2026-12")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.month").value("2026-12"))
			.andExpect(jsonPath("$.days.length()").value(2))
			.andExpect(jsonPath("$.days[0].date").value("2026-12-01"))
			.andExpect(jsonPath("$.days[0].answerId").value(first.getId()))
			.andExpect(jsonPath("$.days[1].date").value("2026-12-31"))
			.andExpect(jsonPath("$.days[1].answerId").value(last.getId()))
			// 날짜 문자열만 담던 예전 필드는 없다
			.andExpect(jsonPath("$.completedDates").doesNotExist());
	}

	@Test
	void 완료한_날이_없는_달은_빈_목록이다() throws Exception {
		User user = saveUser();
		complete(user, day("2026-12-01"), "OS");

		calendar(user, "2026-02")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.month").value("2026-02"))
			.andExpect(jsonPath("$.days.length()").value(0));
	}

	@Test
	void month를_생략하면_사용자_타임존_기준_이번_달이다() throws Exception {
		// UTC+14인 시간대: 서버(UTC·KST)와 달이 다를 수 있는 쪽으로 골라 타임존을 실제로 쓰는지 본다
		String zone = "Pacific/Kiritimati";
		User user = saveUser(zone);
		LocalDate today = LocalDate.now(ZoneId.of(zone));
		Answer answer = complete(user, today, "OS");

		calendar(user, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.month").value(YearMonth.from(today).toString()))
			.andExpect(jsonPath("$.days[0].date").value(today.toString()))
			.andExpect(jsonPath("$.days[0].answerId").value(answer.getId()));
	}

	@Test
	void 캘린더에_남의_완료_날짜는_나오지_않는다() throws Exception {
		User me = saveUser();
		User other = saveUser();
		Answer mine = complete(me, day("2026-12-03"), "OS");
		complete(other, day("2026-12-04"), "OS");

		calendar(me, "2026-12")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.days.length()").value(1))
			.andExpect(jsonPath("$.days[0].date").value("2026-12-03"))
			.andExpect(jsonPath("$.days[0].answerId").value(mine.getId()));
	}

	@Test
	void month_형식이_틀리면_400_VALIDATION_ERROR다() throws Exception {
		User user = saveUser();
		for (String month : List.of("2026-13", "2026-00", "2026-1", "202612", "2026-12-01", "abc", "")) {
			calendar(user, month)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.error.message").isNotEmpty());
		}
	}

	// ---------- 목록 ----------

	@Test
	void 목록은_제출한_답변을_최신순으로_주고_미완료도_포함하며_삭제된_답변은_뺀다() throws Exception {
		User user = saveUser();
		Answer oldest = complete(user, day("2026-12-01"), "OS");
		saveNote(user, oldest, "COMPLETED");
		Answer middle = complete(user, day("2026-12-02"), "Network");
		delete(complete(user, day("2026-12-03"), "OS"));
		Answer newest = submit(user, day("2026-12-04"), "Java");

		history(user, Map.of())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(3))
			.andExpect(jsonPath("$.nextCursor").doesNotExist())
			// 최신(진행 중) 답변: 학습 미완료, 피드백 PENDING, 노트 없음
			.andExpect(jsonPath("$.items[0].answerId").value(newest.getId()))
			.andExpect(jsonPath("$.items[0].answeredDate").value("2026-12-04"))
			.andExpect(jsonPath("$.items[0].conceptTag").value("Java"))
			.andExpect(jsonPath("$.items[0].difficulty").value("ELEMENTARY"))
			.andExpect(jsonPath("$.items[0].questionContent").isNotEmpty())
			.andExpect(jsonPath("$.items[0].feedbackStatus").value("PENDING"))
			.andExpect(jsonPath("$.items[0].learningCompleted").value(false))
			.andExpect(jsonPath("$.items[0].noteStatus").doesNotExist())
			.andExpect(jsonPath("$.items[1].answerId").value(middle.getId()))
			.andExpect(jsonPath("$.items[1].learningCompleted").value(true))
			.andExpect(jsonPath("$.items[1].noteStatus").doesNotExist())
			.andExpect(jsonPath("$.items[2].answerId").value(oldest.getId()))
			.andExpect(jsonPath("$.items[2].feedbackStatus").value("COMPLETED"))
			.andExpect(jsonPath("$.items[2].learningCompleted").value(true))
			.andExpect(jsonPath("$.items[2].noteStatus").value("COMPLETED"))
			// 목록에는 답변 원문과 채점 기준을 싣지 않는다
			.andExpect(jsonPath("$.items[0].content").doesNotExist())
			.andExpect(jsonPath("$.items[0].evaluationCriteria").doesNotExist());
	}

	@Test
	void 기록이_없으면_빈_목록이다() throws Exception {
		history(saveUser(), Map.of())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(0))
			.andExpect(jsonPath("$.nextCursor").doesNotExist());
	}

	@Test
	void nextCursor로_이어_읽으면_중복과_누락_없이_끝까지_읽는다() throws Exception {
		User user = saveUser();
		List<String> expected = new ArrayList<>();
		for (int i = 5; i >= 1; i--) {
			// 답변 id(생성 순서)와 답변일 순서를 일부러 거꾸로 만들어, 정렬이 id가 아니라 답변일 기준인지 본다
			expected.add(submit(user, day("2026-12-0" + i), "OS").getId());
		}

		List<String> read = new ArrayList<>();
		String cursor = null;
		List<Integer> pageSizes = new ArrayList<>();
		do {
			Map<String, String> params = cursor == null ? Map.of("limit", "2") : Map.of("limit", "2", "cursor", cursor);
			String body = history(user, params).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
			List<String> ids = JsonPath.read(body, "$.items[*].answerId");
			read.addAll(ids);
			pageSizes.add(ids.size());
			cursor = JsonPath.read(body, "$.nextCursor");
		} while (cursor != null);

		assertThat(pageSizes).containsExactly(2, 2, 1);
		assertThat(read).containsExactlyElementsOf(expected);
	}

	@Test
	void 마지막_페이지가_limit과_딱_맞으면_nextCursor는_null이다() throws Exception {
		User user = saveUser();
		submit(user, day("2026-12-01"), "OS");
		submit(user, day("2026-12-02"), "OS");

		history(user, Map.of("limit", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.nextCursor").doesNotExist());
	}

	@Test
	void conceptTag로_분야를_거르고_필터와_커서를_함께_쓸_수_있다() throws Exception {
		User user = saveUser();
		Answer os1 = submit(user, day("2026-12-01"), "OS");
		submit(user, day("2026-12-02"), "Network");
		Answer os2 = complete(user, day("2026-12-03"), "OS");
		submit(user, day("2026-12-04"), "Network");

		String body = history(user, Map.of("conceptTag", "OS", "limit", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].answerId").value(os2.getId()))
			.andExpect(jsonPath("$.nextCursor").value(os2.getId()))
			.andReturn().getResponse().getContentAsString();

		history(user, Map.of("conceptTag", "OS", "limit", "1", "cursor", JsonPath.read(body, "$.nextCursor")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].answerId").value(os1.getId()))
			.andExpect(jsonPath("$.items[0].conceptTag").value("OS"))
			.andExpect(jsonPath("$.nextCursor").doesNotExist());
	}

	@Test
	void 커서로_쓴_내_답변이_그사이_삭제돼도_이어서_읽는다() throws Exception {
		User user = saveUser();
		Answer first = submit(user, day("2026-12-01"), "OS");
		Answer second = submit(user, day("2026-12-02"), "OS");
		submit(user, day("2026-12-03"), "OS");

		String body = history(user, Map.of("limit", "2")).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		assertThat((String) JsonPath.read(body, "$.nextCursor")).isEqualTo(second.getId());
		delete(second);

		history(user, Map.of("limit", "2", "cursor", second.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].answerId").value(first.getId()));
	}

	@Test
	void 목록에_남의_답변은_나오지_않고_남의_답변을_커서로_쓰면_400이다() throws Exception {
		User me = saveUser();
		User other = saveUser();
		Answer mine = submit(me, day("2026-12-01"), "OS");
		Answer others = submit(other, day("2026-12-02"), "OS");

		history(me, Map.of())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].answerId").value(mine.getId()));
		history(me, Map.of("cursor", others.getId()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
	}

	@Test
	void 잘못된_분야_limit_커서는_400_VALIDATION_ERROR다() throws Exception {
		User user = saveUser();
		List<Map<String, String>> invalid = List.of(
			Map.of("conceptTag", "Kotlin"),
			Map.of("conceptTag", "os"),        // 분야 이름은 대소문자까지 정확히 같아야 한다
			Map.of("conceptTag", ""),
			Map.of("limit", "0"),
			Map.of("limit", "51"),
			Map.of("limit", "-1"),
			Map.of("limit", "abc"),
			Map.of("limit", "99999999999"),
			Map.of("cursor", "0".repeat(26)),  // 없는 답변(ULID 형식은 맞음)
			Map.of("cursor", ""),
			Map.of("cursor", "0".repeat(25) + "\u0000"),  // NUL: PostgreSQL text에 넣을 수 없어 DB까지 가면 500이 된다
			Map.of("cursor", "not-a-ulid"));
		for (Map<String, String> params : invalid) {
			history(user, params)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.error.message").isNotEmpty());
		}
		history(user, Map.of("limit", "50")).andExpect(status().isOk());
		history(user, Map.of("limit", "1")).andExpect(status().isOk());
	}

	// ---------- 인증 ----------

	@Test
	void 토큰이_없으면_401이고_탈퇴한_계정은_TOKEN_INVALID다() throws Exception {
		User user = saveUser();
		complete(user, day("2026-12-01"), "OS");

		mockMvc.perform(get("/history")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/history/calendar")).andExpect(status().isUnauthorized());

		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
		entityManager.clear();
		history(user, Map.of())
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"))
			.andExpect(jsonPath("$.items").doesNotExist());
		calendar(user, "2026-12")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"))
			.andExpect(jsonPath("$.days").doesNotExist());
	}
}
