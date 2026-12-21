package com.example.iknewit.answer;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserStreak;
import com.example.iknewit.user.UserStreakRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.ZoneId;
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

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AnswerCompleteApiTest {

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
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;

	private final String tag = "CP-" + UUID.randomUUID().toString().substring(0, 8);

	// 사용자 타임존 기준 오늘 (Asia/Seoul)
	private LocalDate today() {
		return LocalDate.now(ZoneId.of("Asia/Seoul"));
	}

	private User saveUser() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("cp-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("완료")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		streakRepository.saveAndFlush(UserStreak.builder().userId(user.getId()).build());
		return user;
	}

	// 피드백이 COMPLETED인 답변을 만든다 (학습 완료의 전제 조건)
	private Answer saveAnswer(User user, LocalDate date) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("완료 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		Answer answer = answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(date).build());
		setFeedbackStatus(answer, FeedbackStatus.COMPLETED);
		return answer;
	}

	// DB에 직접 맞추고, 서비스가 최신 값을 읽도록 영속성 컨텍스트를 비운다
	private void setFeedbackStatus(Answer answer, FeedbackStatus status) {
		entityManager.flush();
		jdbcTemplate.update("update answers set feedback_status = ?::feedback_status where id = ?", status.name(), answer.getId());
		entityManager.clear();
	}

	private void setStreak(User user, int current, int longest, LocalDate last) {
		entityManager.flush();
		jdbcTemplate.update("update user_streaks set current_streak = ?, longest_streak = ?, last_learned_date = ? where user_id = ?",
			current, longest, last == null ? null : java.sql.Date.valueOf(last), user.getId());
		entityManager.clear();
	}

	private String learningStatus(Answer answer) {
		return jdbcTemplate.queryForObject("select status::text from answers where id = ?", String.class, answer.getId());
	}

	private int storedCurrent(User user) {
		return jdbcTemplate.queryForObject("select current_streak from user_streaks where user_id = ?", Integer.class, user.getId());
	}

	private ResultActions complete(User user, String answerId) throws Exception {
		return mockMvc.perform(post("/answers/" + answerId + "/complete")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtProvider.createAccessToken(user.getId())));
	}

	@Test
	void 피드백을_받은_답변을_완료하면_스트릭이_1이_된다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user, today());

		complete(user, answer.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.answerId").value(answer.getId()))
			.andExpect(jsonPath("$.status").value("COMPLETED"))
			.andExpect(jsonPath("$.streak.current").value(1))
			.andExpect(jsonPath("$.streak.longest").value(1))
			.andExpect(jsonPath("$.streak.learnedToday").value(true));

		assertThat(learningStatus(answer)).isEqualTo("COMPLETED");
		assertThat(storedCurrent(user)).isEqualTo(1);
	}

	@Test
	void 피드백이_아직_안_끝났거나_실패한_답변은_완료할_수_없다() throws Exception {
		User user = saveUser();
		Answer pending = saveAnswer(user, today());
		setFeedbackStatus(pending, FeedbackStatus.PENDING);
		Answer failed = saveAnswer(user, today().minusDays(1));
		setFeedbackStatus(failed, FeedbackStatus.FAILED);

		complete(user, pending.getId())
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("FEEDBACK_NOT_READY"));
		complete(user, failed.getId())
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("FEEDBACK_NOT_READY"));

		// 거절되었으니 학습 상태와 스트릭은 그대로다
		assertThat(learningStatus(pending)).isEqualTo("SUBMITTED");
		assertThat(learningStatus(failed)).isEqualTo("SUBMITTED");
		assertThat(storedCurrent(user)).isZero();
	}

	@Test
	void 이미_완료한_답변을_다시_완료해도_같은_응답이고_스트릭은_그대로다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user, today());
		complete(user, answer.getId()).andExpect(status().isOk());

		complete(user, answer.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("COMPLETED"))
			.andExpect(jsonPath("$.streak.current").value(1))
			.andExpect(jsonPath("$.streak.longest").value(1))
			.andExpect(jsonPath("$.streak.learnedToday").value(true));
		complete(user, answer.getId()).andExpect(status().isOk());

		assertThat(storedCurrent(user)).isEqualTo(1);
	}

	@Test
	void 어제와_오늘_연속으로_완료하면_스트릭이_2가_된다() throws Exception {
		User user = saveUser();
		Answer yesterday = saveAnswer(user, today().minusDays(1));
		Answer todays = saveAnswer(user, today());

		complete(user, yesterday.getId())
			.andExpect(jsonPath("$.streak.current").value(1))
			// 마지막 학습일이 어제라 아직 오늘은 학습하지 않은 것이다
			.andExpect(jsonPath("$.streak.learnedToday").value(false));
		complete(user, todays.getId())
			.andExpect(jsonPath("$.streak.current").value(2))
			.andExpect(jsonPath("$.streak.longest").value(2))
			.andExpect(jsonPath("$.streak.learnedToday").value(true));
	}

	@Test
	void 하루_넘게_쉬었다가_완료하면_1부터_다시_시작하고_최장_기록은_유지한다() throws Exception {
		User user = saveUser();
		setStreak(user, 3, 3, today().minusDays(5));
		Answer answer = saveAnswer(user, today());

		complete(user, answer.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.streak.current").value(1))
			.andExpect(jsonPath("$.streak.longest").value(3))
			.andExpect(jsonPath("$.streak.learnedToday").value(true));
	}

	@Test
	void 같은_날의_답변을_지우고_다시_답해_완료해도_스트릭이_두_번_늘지_않는다() throws Exception {
		User user = saveUser();
		Answer first = saveAnswer(user, today());
		complete(user, first.getId()).andExpect(jsonPath("$.streak.current").value(1));
		// 첫 답변을 삭제(soft delete)하고 같은 날 다시 답변해서 완료한다
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", first.getId());
		entityManager.clear();
		Answer second = saveAnswer(user, today());

		complete(user, second.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.streak.current").value(1))
			.andExpect(jsonPath("$.streak.longest").value(1));
	}

	@Test
	void 오늘을_먼저_완료한_뒤_뒤늦게_어제_답변을_완료해도_스트릭은_바뀌지_않는다() throws Exception {
		User user = saveUser();
		Answer yesterday = saveAnswer(user, today().minusDays(1));
		Answer todays = saveAnswer(user, today());
		complete(user, todays.getId()).andExpect(jsonPath("$.streak.current").value(1));

		complete(user, yesterday.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("COMPLETED"))
			.andExpect(jsonPath("$.streak.current").value(1))
			.andExpect(jsonPath("$.streak.longest").value(1));

		// 어제 답변도 완료 상태는 된다
		assertThat(learningStatus(yesterday)).isEqualTo("COMPLETED");
	}

	@Test
	void 학습_완료가_AI_피드백_상태를_바꾸지_않는다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user, today());

		complete(user, answer.getId()).andExpect(status().isOk());

		assertThat(jdbcTemplate.queryForObject("select feedback_status::text from answers where id = ?", String.class, answer.getId()))
			.isEqualTo("COMPLETED");
	}

	@Test
	void 남의_답변과_없는_답변과_삭제된_답변은_같은_403이다() throws Exception {
		User owner = saveUser();
		User other = saveUser();
		Answer answer = saveAnswer(owner, today());
		Answer deleted = saveAnswer(owner, today().minusDays(1));
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", deleted.getId());
		entityManager.clear();

		complete(other, answer.getId()).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		complete(owner, "01HNOTEXISTANSWERID00000").andExpect(status().isForbidden());
		complete(owner, deleted.getId()).andExpect(status().isForbidden());

		// 남이 눌러도 내 답변과 스트릭은 그대로다
		assertThat(learningStatus(answer)).isEqualTo("SUBMITTED");
		assertThat(storedCurrent(owner)).isZero();
		assertThat(storedCurrent(other)).isZero();
	}

	@Test
	void 탈퇴한_계정의_토큰으로는_완료할_수_없다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user, today());
		User withdrawn = userRepository.findById(user.getId()).orElseThrow();
		withdrawn.softDelete();
		userRepository.saveAndFlush(withdrawn);

		complete(user, answer.getId())
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));

		assertThat(learningStatus(answer)).isEqualTo("SUBMITTED");
		assertThat(storedCurrent(user)).isZero();
	}

	@Test
	void 토큰이_없으면_401이다() throws Exception {
		mockMvc.perform(post("/answers/01HXXX/complete"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
	}

	@Test
	void 스트릭_행이_없는_사용자도_완료할_수_있다() throws Exception {
		User user = saveUser();
		jdbcTemplate.update("delete from user_streaks where user_id = ?", user.getId());
		entityManager.clear();
		Answer answer = saveAnswer(user, today());

		complete(user, answer.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.streak.current").value(1));
		assertThat(storedCurrent(user)).isEqualTo(1);
	}
}
