package com.example.iknewit.answer;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.iknewit.common.LevelType;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
@SpringBootTest
@Transactional
class StaleFeedbackRecoveryTest {

	@Autowired
	StaleFeedbackRecoveryScheduler scheduler;
	@Autowired
	AnswerFeedbackService feedbackService;
	@Autowired
	UserRepository userRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;
	@Autowired
	Environment environment;

	private final String tag = "SR-" + UUID.randomUUID().toString().substring(0, 8);
	private int dayOffset = 0;
	// 시각 비교가 경계에서 흔들리지 않도록 DB(timestamptz) 정밀도인 마이크로초로 맞춘다
	private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("sr-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("복구")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	// 사용자당 하루 1건(부분 UNIQUE 인덱스)이라 같은 사용자의 답변은 날짜를 하루씩 달리한다
	private Answer saveAnswer(User user) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("복구 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		return answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(LocalDate.now().minusDays(dayOffset++)).build());
	}

	// 상태와 분석 요청 시각을 DB에 직접 맞추고, 이후 조회가 최신 값을 읽도록 영속성 컨텍스트를 비운다
	private void setState(Answer answer, FeedbackStatus status, Instant requestedAt) {
		entityManager.flush();
		jdbcTemplate.update("update answers set feedback_status = ?::feedback_status, feedback_requested_at = ? where id = ?",
			status.name(), Timestamp.from(requestedAt), answer.getId());
		entityManager.clear();
	}

	private String statusOf(Answer answer) {
		return jdbcTemplate.queryForObject("select feedback_status::text from answers where id = ?", String.class, answer.getId());
	}

	private String failureReasonOf(Answer answer) {
		return jdbcTemplate.queryForObject("select feedback_failure_reason::text from answers where id = ?", String.class,
			answer.getId());
	}

	private Instant requestedAtOf(Answer answer) {
		return jdbcTemplate.queryForObject("select feedback_requested_at from answers where id = ?", Timestamp.class,
			answer.getId()).toInstant();
	}

	@Test
	void 요청한_지_10분을_넘긴_PENDING만_FAILED로_되돌린다() {
		User user = saveUser();
		Answer stale = saveAnswer(user);
		setState(stale, FeedbackStatus.PENDING, now.minus(Duration.ofMinutes(11)));
		Answer fresh = saveAnswer(user);
		setState(fresh, FeedbackStatus.PENDING, now.minus(Duration.ofMinutes(9)));

		int recovered = scheduler.recover(now);

		assertThat(recovered).isGreaterThanOrEqualTo(1);
		assertThat(statusOf(stale)).isEqualTo("FAILED");
		assertThat(statusOf(fresh)).isEqualTo("PENDING");
		// 복구된 답변에는 "분석이 끊겼다"는 원인이 남고, 아직 기다리는 답변에는 원인이 없다
		assertThat(failureReasonOf(stale)).isEqualTo("ANALYSIS_INTERRUPTED");
		assertThat(failureReasonOf(fresh)).isNull();
	}

	@Test
	void 정확히_10분은_아직_갇힌_것으로_보지_않고_1초라도_넘으면_되돌린다() {
		User user = saveUser();
		Answer exactly = saveAnswer(user);
		setState(exactly, FeedbackStatus.PENDING, now.minus(Duration.ofMinutes(10)));
		Answer over = saveAnswer(user);
		setState(over, FeedbackStatus.PENDING, now.minus(Duration.ofMinutes(10)).minusSeconds(1));

		scheduler.recover(now);

		assertThat(statusOf(exactly)).isEqualTo("PENDING");
		assertThat(statusOf(over)).isEqualTo("FAILED");
	}

	@Test
	void 이미_끝난_답변은_오래됐어도_건드리지_않는다() {
		User user = saveUser();
		Instant old = now.minus(Duration.ofHours(3));
		Answer completed = saveAnswer(user);
		setState(completed, FeedbackStatus.COMPLETED, old);
		Answer failed = saveAnswer(user);
		setState(failed, FeedbackStatus.FAILED, old);

		scheduler.recover(now);

		assertThat(statusOf(completed)).isEqualTo("COMPLETED");
		assertThat(statusOf(failed)).isEqualTo("FAILED");
	}

	@Test
	void 삭제된_답변은_건드리지_않는다() {
		User user = saveUser();
		Answer deleted = saveAnswer(user);
		setState(deleted, FeedbackStatus.PENDING, now.minus(Duration.ofHours(1)));
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", deleted.getId());

		scheduler.recover(now);

		assertThat(statusOf(deleted)).isEqualTo("PENDING");
	}

	@Test
	void 갇혔다가_풀린_답변을_재시도하면_요청_시각이_갱신되어_바로_다시_되돌려지지_않는다() {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		Instant old = now.minus(Duration.ofMinutes(30));
		setState(answer, FeedbackStatus.PENDING, old);
		scheduler.recover(now);
		assertThat(statusOf(answer)).isEqualTo("FAILED");

		// 사용자가 재시도: FAILED → PENDING이 되고 요청 시각이 지금으로 갱신된다
		feedbackService.retry(user.getId(), answer.getId());

		assertThat(statusOf(answer)).isEqualTo("PENDING");
		assertThat(requestedAtOf(answer)).isAfter(old.plus(Duration.ofMinutes(20)));
		// 재시도 직후에 복구 작업이 돌아도 다시 FAILED가 되지 않는다
		scheduler.recover(Instant.now());
		assertThat(statusOf(answer)).isEqualTo("PENDING");
	}

	@Test
	void 제출한_답변의_요청_시각은_저장한_시각이다() {
		User user = saveUser();
		Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);

		Answer answer = saveAnswer(user);

		Instant requestedAt = requestedAtOf(answer);
		assertThat(requestedAt).isBetween(before, Instant.now().plusSeconds(1));
	}

	@Test
	void 테스트_환경에서는_복구_주기_작업이_사실상_꺼져_있다() {
		// build.gradle의 test 설정이 준 값. 이 값이 사라지면 캐시된 컨텍스트의 스케줄러가 테스트 도중 DB를 바꿔 테스트가 흔들린다
		assertThat(environment.getProperty("ai.feedback.stale-check-interval")).isEqualTo("PT24H");
	}

	@Test
	void 기준_시간은_설정값이고_양수여야_한다() {
		assertThat(environment.getProperty("ai.feedback.stale-pending-timeout")).isEqualTo("10m");
		assertThatThrownBy(() -> new StaleFeedbackRecoveryScheduler(answerRepository, Duration.ZERO))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new StaleFeedbackRecoveryScheduler(answerRepository, Duration.ofMinutes(-1)))
			.isInstanceOf(IllegalStateException.class);
	}
}
