package com.example.iknewit.answer;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.note.NoteRequested;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserStreak;
import com.example.iknewit.user.UserStreakRepository;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
// (롤백되므로 커밋 후 실행되는 노트 생성 리스너는 동작하지 않고, 발행된 이벤트는 RecordApplicationEvents로 확인한다)
// 주기 작업은 테스트 JVM에서 돌지 않게 해 두었으므로(build.gradle) complete()를 직접 호출해서 검증한다
@SpringBootTest
@Transactional
@RecordApplicationEvents
class AbandonedLearningSchedulerTest {

	@Autowired
	AbandonedLearningScheduler scheduler;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserStreakRepository streakRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;
	@Autowired
	ApplicationEvents events;

	private final String tag = "AB-" + UUID.randomUUID().toString().substring(0, 8);
	private int dayOffset = 0;
	// 시각 비교가 경계에서 흔들리지 않도록 DB(timestamptz) 정밀도인 마이크로초로 맞춘다
	private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

	private User saveUser() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("ab-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("이탈")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		streakRepository.saveAndFlush(UserStreak.builder().userId(user.getId()).build());
		return user;
	}

	// 피드백이 COMPLETED이고 viewedAgo 전에 피드백을 처음 확인한 답변(null이면 확인한 적 없음)을 만든다
	private Answer saveAnswer(User user, Duration viewedAgo, LocalDate date) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("이탈 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		Answer answer = answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(date).build());
		jdbcTemplate.update("update answers set feedback_status = 'COMPLETED'::feedback_status, feedback_viewed_at = ? where id = ?",
			viewedAgo == null ? null : Timestamp.from(now.minus(viewedAgo)), answer.getId());
		entityManager.clear();
		return answer;
	}

	private Answer saveAnswer(User user, Duration viewedAgo) {
		return saveAnswer(user, viewedAgo, LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(dayOffset++));
	}

	private String learningStatus(Answer answer) {
		return jdbcTemplate.queryForObject("select status::text from answers where id = ?", String.class, answer.getId());
	}

	private int noteRows(Answer answer) {
		return jdbcTemplate.queryForObject("select count(*) from learning_notes where answer_id = ?", Integer.class,
			answer.getId());
	}

	@Test
	void 피드백을_확인한_지_30분을_넘긴_답변은_자동으로_학습_완료된다() {
		User user = saveUser();
		Answer abandoned = saveAnswer(user, Duration.ofMinutes(31), LocalDate.now(ZoneId.of("Asia/Seoul")));

		int completed = scheduler.complete(now);

		assertThat(completed).isGreaterThanOrEqualTo(1);
		assertThat(learningStatus(abandoned)).isEqualTo("COMPLETED");
		// 명시적 완료와 같은 경로라 스트릭이 반영되고 PENDING 노트가 만들어진다
		assertThat(jdbcTemplate.queryForObject("select current_streak from user_streaks where user_id = ?",
			Integer.class, user.getId())).isEqualTo(1);
		assertThat(noteRows(abandoned)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("select status::text from learning_notes where answer_id = ?",
			String.class, abandoned.getId())).isEqualTo("PENDING");
		assertThat(events.stream(NoteRequested.class).map(NoteRequested::answerId).toList()).contains(abandoned.getId());
	}

	@Test
	void 아직_30분이_지나지_않았거나_정확히_30분이면_완료하지_않는다() {
		User user = saveUser();
		Answer recent = saveAnswer(user, Duration.ofMinutes(29));
		Answer exactly = saveAnswer(user, Duration.ofMinutes(30));
		Answer over = saveAnswer(user, Duration.ofMinutes(30).plusSeconds(1));

		scheduler.complete(now);

		assertThat(learningStatus(recent)).isEqualTo("SUBMITTED");
		assertThat(learningStatus(exactly)).isEqualTo("SUBMITTED");
		assertThat(learningStatus(over)).isEqualTo("COMPLETED");
		assertThat(noteRows(recent)).isZero();
		assertThat(noteRows(exactly)).isZero();
	}

	@Test
	void 피드백을_한_번도_확인하지_않은_답변은_완료하지_않는다() {
		User user = saveUser();
		Answer unseen = saveAnswer(user, null);

		scheduler.complete(now);

		assertThat(learningStatus(unseen)).isEqualTo("SUBMITTED");
		assertThat(noteRows(unseen)).isZero();
	}

	@Test
	void 피드백이_COMPLETED가_아니면_완료하지_않는다() {
		User user = saveUser();
		Answer pending = saveAnswer(user, Duration.ofHours(2));
		jdbcTemplate.update("update answers set feedback_status = 'PENDING'::feedback_status where id = ?", pending.getId());
		Answer failed = saveAnswer(user, Duration.ofHours(2));
		jdbcTemplate.update("update answers set feedback_status = 'FAILED'::feedback_status where id = ?", failed.getId());
		entityManager.clear();

		scheduler.complete(now);

		assertThat(learningStatus(pending)).isEqualTo("SUBMITTED");
		assertThat(learningStatus(failed)).isEqualTo("SUBMITTED");
	}

	@Test
	void 이미_완료한_답변은_건드리지_않는다() {
		User user = saveUser();
		Answer done = saveAnswer(user, Duration.ofHours(2));
		jdbcTemplate.update("update answers set status = 'COMPLETED'::answer_status where id = ?", done.getId());
		entityManager.clear();

		scheduler.complete(now);

		assertThat(noteRows(done)).isZero();
		assertThat(jdbcTemplate.queryForObject("select current_streak from user_streaks where user_id = ?",
			Integer.class, user.getId())).isZero();
	}

	@Test
	void 학습_상태가_FEEDBACK_READY인_답변도_이탈하면_완료한다() {
		User user = saveUser();
		Answer ready = saveAnswer(user, Duration.ofHours(1));
		jdbcTemplate.update("update answers set status = 'FEEDBACK_READY'::answer_status where id = ?", ready.getId());
		entityManager.clear();

		scheduler.complete(now);

		assertThat(learningStatus(ready)).isEqualTo("COMPLETED");
	}

	@Test
	void 삭제된_답변과_탈퇴한_사용자의_답변은_건드리지_않는다() {
		User user = saveUser();
		Answer deleted = saveAnswer(user, Duration.ofHours(2));
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", deleted.getId());
		User withdrawn = saveUser();
		Answer ofWithdrawn = saveAnswer(withdrawn, Duration.ofHours(2));
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", withdrawn.getId());
		entityManager.clear();

		scheduler.complete(now);

		assertThat(learningStatus(deleted)).isEqualTo("SUBMITTED");
		assertThat(learningStatus(ofWithdrawn)).isEqualTo("SUBMITTED");
		assertThat(noteRows(deleted)).isZero();
		assertThat(noteRows(ofWithdrawn)).isZero();
	}

	@Test
	void 여러_번_돌아도_답변당_한_번만_완료하고_노트는_하나다() {
		User user = saveUser();
		Answer abandoned = saveAnswer(user, Duration.ofHours(1), LocalDate.now(ZoneId.of("Asia/Seoul")));

		scheduler.complete(now);
		scheduler.complete(now);
		scheduler.complete(now.plusSeconds(60));

		assertThat(learningStatus(abandoned)).isEqualTo("COMPLETED");
		assertThat(noteRows(abandoned)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("select current_streak from user_streaks where user_id = ?",
			Integer.class, user.getId())).isEqualTo(1);
		assertThat(events.stream(NoteRequested.class).filter(e -> e.answerId().equals(abandoned.getId())).count()).isEqualTo(1);
	}
}
