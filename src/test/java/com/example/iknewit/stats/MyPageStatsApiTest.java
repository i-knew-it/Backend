package com.example.iknewit.stats;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserLevel;
import com.example.iknewit.user.UserLevelRepository;
import com.example.iknewit.user.UserRepository;
import com.github.f4b6a3.ulid.UlidCreator;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.ZoneId;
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

// 마이페이지 학습 통계·잔디·노트 내보내기. 데이터는 DB에 직접 맞추고, 트랜잭션 롤백이라 DB에 남지 않는다
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MyPageStatsApiTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserLevelRepository levelRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;

	private LocalDate today() {
		return LocalDate.now(ZoneId.of("Asia/Seoul"));
	}

	private User saveUser(String... fields) {
		User user = userRepository.saveAndFlush(User.builder()
			.email("st-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("통계")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		for (String field : fields) {
			levelRepository.saveAndFlush(UserLevel.builder().userId(user.getId()).conceptTag(field)
				.level(LevelType.BEGINNER).build());
		}
		return user;
	}

	private Question saveQuestion(String tag) {
		return questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.ELEMENTARY).source(QuestionSource.PRESET)
			.content("통계 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
	}

	// 답변과 피드백 항목(판정 이름들)을 만든다. completed면 학습 완료 상태로 바꾼다
	private Answer saveAnswer(User user, String tag, LocalDate date, boolean completed, String... judgments) {
		Answer answer = answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(saveQuestion(tag).getId()).content("통계용 답변입니다 열 글자 이상")
			.answeredDate(date).build());
		entityManager.flush();
		if (completed) {
			jdbcTemplate.update("update answers set status = 'COMPLETED'::answer_status where id = ?", answer.getId());
		}
		for (String judgment : judgments) {
			jdbcTemplate.update("insert into answer_feedback_items (id, answer_id, judgment, reason) "
				+ "values (?, ?, ?::judgment_type, ?)", ulid(), answer.getId(), judgment, "이유");
		}
		entityManager.clear();
		return answer;
	}

	private void deleteAnswer(Answer answer) {
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", answer.getId());
	}

	private void saveNote(Answer answer, String status, String content) {
		jdbcTemplate.update("insert into learning_notes (id, answer_id, user_id, content, status) "
			+ "values (?, ?, ?, ?, ?::note_status)", ulid(), answer.getId(), answer.getUserId(), content, status);
	}

	private static String ulid() {
		return UlidCreator.getMonotonicUlid().toString();
	}

	private ResultActions call(User user, String path) throws Exception {
		return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtProvider.createAccessToken(user.getId())));
	}

	// ---------- 통계 ----------

	@Test
	void 아직_학습하지_않은_사용자는_0이고_설정한_분야가_빈_성취도로_나온다() throws Exception {
		User user = saveUser("OS", "DB");

		call(user, "/users/me/stats")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalLearnedDays").value(0))
			.andExpect(jsonPath("$.totalAnswers").value(0))
			.andExpect(jsonPath("$.streak.current").value(0))
			.andExpect(jsonPath("$.fields[*].conceptTag", contains("OS", "DB")))
			.andExpect(jsonPath("$.fields[0].learnedCount").value(0))
			.andExpect(jsonPath("$.fields[0].accuracy").value(nullValue()))
			.andExpect(jsonPath("$.weakFields", hasSize(0)));
	}

	@Test
	void 학습을_완료한_답변만_성취도에_세고_삭제된_답변은_어디에도_세지_않는다() throws Exception {
		User user = saveUser("DB");
		saveAnswer(user, "DB", today(), true, "CORRECT", "CORRECT", "MISSING", "UNCERTAIN");
		saveAnswer(user, "DB", today().minusDays(1), true, "CORRECT", "WRONG");
		// 학습 중인 답변: 답변 수에는 들어가지만 성취도·학습일에는 안 들어간다
		saveAnswer(user, "DB", today().minusDays(2), false, "MISSING", "MISSING");
		deleteAnswer(saveAnswer(user, "DB", today().minusDays(3), true, "WRONG", "WRONG"));

		call(user, "/users/me/stats")
			.andExpect(jsonPath("$.totalLearnedDays").value(2))
			.andExpect(jsonPath("$.totalAnswers").value(3))
			.andExpect(jsonPath("$.fields", hasSize(1)))
			.andExpect(jsonPath("$.fields[0].conceptTag").value("DB"))
			.andExpect(jsonPath("$.fields[0].learnedCount").value(2))
			.andExpect(jsonPath("$.fields[0].correct").value(3))
			.andExpect(jsonPath("$.fields[0].missing").value(1))
			.andExpect(jsonPath("$.fields[0].wrong").value(1))
			// 3 / (3 + 1 + 1) = 0.6, 판단 보류는 빼고 센다
			.andExpect(jsonPath("$.fields[0].accuracy").value(0.6));
	}

	@Test
	void 설정의_분야가_설정_순서대로_먼저_오고_설정에서_뺀_분야는_뒤에_이름순으로_온다() throws Exception {
		User user = saveUser("Spring", "OS");
		saveAnswer(user, "Network", today(), true, "CORRECT");
		saveAnswer(user, "Algorithm", today().minusDays(1), true, "CORRECT");
		saveAnswer(user, "OS", today().minusDays(2), true, "MISSING");

		call(user, "/users/me/stats")
			.andExpect(jsonPath("$.fields[*].conceptTag", contains("Spring", "OS", "Algorithm", "Network")));
	}

	@Test
	void 약한_분야는_3회_이상_학습한_분야_중_성취도가_낮은_순으로_최대_3개다() throws Exception {
		User user = saveUser("OS", "DB", "Java", "Network", "Spring");
		LocalDate day = today();
		// OS 0.33, DB 0.5, Java 1.0, Network 0.0(2회뿐이라 제외), Spring 0.67
		for (String[] judgments : List.of(new String[] {"CORRECT"}, new String[] {"MISSING"}, new String[] {"WRONG"})) {
			saveAnswer(user, "OS", day, true, judgments);
			day = day.minusDays(1);
		}
		for (String[] judgments : List.of(new String[] {"CORRECT"}, new String[] {"MISSING"}, new String[] {"CORRECT", "WRONG"})) {
			saveAnswer(user, "DB", day, true, judgments);
			day = day.minusDays(1);
		}
		for (int i = 0; i < 3; i++) {
			saveAnswer(user, "Java", day, true, "CORRECT");
			day = day.minusDays(1);
		}
		for (int i = 0; i < 2; i++) {
			saveAnswer(user, "Network", day, true, "WRONG");
			day = day.minusDays(1);
		}
		for (String[] judgments : List.of(new String[] {"CORRECT"}, new String[] {"CORRECT"}, new String[] {"MISSING"})) {
			saveAnswer(user, "Spring", day, true, judgments);
			day = day.minusDays(1);
		}

		call(user, "/users/me/stats")
			.andExpect(jsonPath("$.weakFields", contains("OS", "DB", "Spring")));
	}

	@Test
	void 남의_기록은_세지_않고_탈퇴한_계정은_401이다() throws Exception {
		User user = saveUser("OS");
		User other = saveUser("OS");
		saveAnswer(other, "OS", today(), true, "CORRECT");

		call(user, "/users/me/stats").andExpect(jsonPath("$.totalAnswers").value(0))
			.andExpect(jsonPath("$.fields[0].learnedCount").value(0));

		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
		call(user, "/users/me/stats").andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		call(user, "/users/me/stats/grass").andExpect(status().isUnauthorized());
		call(user, "/notes/export").andExpect(status().isUnauthorized());
	}

	// ---------- 잔디 ----------

	@Test
	void 잔디는_to를_포함한_최근_365일에_학습을_완료한_날만_준다() throws Exception {
		User user = saveUser("OS");
		LocalDate to = LocalDate.of(2026, 12, 13);
		Answer first = saveAnswer(user, "OS", to.minusDays(364), true, "CORRECT");
		saveAnswer(user, "OS", to.minusDays(365), true, "CORRECT");
		Answer last = saveAnswer(user, "OS", to, true, "CORRECT");
		saveAnswer(user, "OS", to.minusDays(10), false, "CORRECT");
		saveAnswer(user, "OS", to.plusDays(1), true, "CORRECT");

		call(user, "/users/me/stats/grass?to=" + to)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.from").value(to.minusDays(364).toString()))
			.andExpect(jsonPath("$.to").value(to.toString()))
			.andExpect(jsonPath("$.days[*].date", contains(to.minusDays(364).toString(), to.toString())))
			.andExpect(jsonPath("$.days[*].answerId", contains(first.getId(), last.getId())));
	}

	@Test
	void 잔디의_to를_생략하면_사용자_타임존_기준_오늘까지이고_형식이_틀리면_400이다() throws Exception {
		User user = saveUser("OS");
		saveAnswer(user, "OS", today(), true, "CORRECT");

		call(user, "/users/me/stats/grass")
			.andExpect(jsonPath("$.to").value(today().toString()))
			.andExpect(jsonPath("$.days", hasSize(1)));
		for (String to : List.of("2026-1-3", "20261213", "2026-13-01", "1999-12-31", "+30000-01-01")) {
			call(user, "/users/me/stats/grass?to=" + to).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		}
	}

	// ---------- 노트 내보내기 ----------

	@Test
	void 완료된_노트만_답변일_오름차순으로_내보낸다() throws Exception {
		User user = saveUser("OS");
		Answer newer = saveAnswer(user, "OS", today(), true, "CORRECT");
		Answer older = saveAnswer(user, "DB", today().minusDays(3), true, "CORRECT");
		Answer pending = saveAnswer(user, "OS", today().minusDays(1), true, "CORRECT");
		Answer failed = saveAnswer(user, "OS", today().minusDays(2), true, "CORRECT");
		Answer deleted = saveAnswer(user, "OS", today().minusDays(4), true, "CORRECT");
		saveNote(newer, "COMPLETED", "## 새 노트");
		saveNote(older, "COMPLETED", "## 옛 노트");
		saveNote(pending, "PENDING", null);
		saveNote(failed, "FAILED", null);
		saveNote(deleted, "COMPLETED", "## 지운 답변의 노트");
		deleteAnswer(deleted);
		User other = saveUser("OS");
		saveNote(saveAnswer(other, "OS", today(), true, "CORRECT"), "COMPLETED", "## 남의 노트");

		call(user, "/notes/export")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.notes", hasSize(2)))
			.andExpect(jsonPath("$.notes[0].answerId").value(older.getId()))
			// 기대 날짜는 저장한 답변에서 읽는다(저장 뒤 자정을 넘으면 today()가 하루 밀려 실패하지 않게, PR #85 리뷰)
			.andExpect(jsonPath("$.notes[0].answeredDate").value(older.getAnsweredDate().toString()))
			.andExpect(jsonPath("$.notes[0].conceptTag").value("DB"))
			.andExpect(jsonPath("$.notes[0].difficulty").value("ELEMENTARY"))
			.andExpect(jsonPath("$.notes[0].question").isNotEmpty())
			.andExpect(jsonPath("$.notes[0].content").value("## 옛 노트"))
			.andExpect(jsonPath("$.notes[1].content").value("## 새 노트"));
	}

	@Test
	void 노트가_없으면_빈_배열이다() throws Exception {
		call(saveUser("OS"), "/notes/export").andExpect(jsonPath("$.notes", hasSize(0)));
	}
}
