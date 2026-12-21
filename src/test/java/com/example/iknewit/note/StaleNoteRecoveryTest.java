package com.example.iknewit.note;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
// 주기 작업은 테스트 JVM에서 돌지 않게 해 두었으므로(build.gradle) recover()를 직접 호출해서 검증한다
@SpringBootTest
@Transactional
class StaleNoteRecoveryTest {

	@Autowired
	StaleNoteRecoveryScheduler scheduler;
	@Autowired
	NoteService noteService;
	@Autowired
	LearningNoteRepository noteRepository;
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

	private final String tag = "SN-" + UUID.randomUUID().toString().substring(0, 8);
	private int dayOffset = 0;
	// 시각 비교가 경계에서 흔들리지 않도록 DB(timestamptz) 정밀도인 마이크로초로 맞춘다
	private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("sn-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("노트복구")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	// 지정한 상태와 updated_at의 노트를 만든다(사용자당 하루 1건이라 같은 사용자의 답변은 날짜를 하루씩 달리한다)
	private Answer saveNote(User user, NoteStatus status, Instant updatedAt) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("복구 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		Answer answer = answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(LocalDate.now().minusDays(dayOffset++)).build());
		noteRepository.saveAndFlush(LearningNote.builder().answerId(answer.getId()).userId(user.getId()).build());
		jdbcTemplate.update("update learning_notes set status = ?::note_status, updated_at = ? where answer_id = ?",
			status.name(), Timestamp.from(updatedAt), answer.getId());
		entityManager.clear();
		return answer;
	}

	private String statusOf(Answer answer) {
		return jdbcTemplate.queryForObject("select status::text from learning_notes where answer_id = ?", String.class,
			answer.getId());
	}

	private Instant updatedAtOf(Answer answer) {
		return jdbcTemplate.queryForObject("select updated_at from learning_notes where answer_id = ?", Timestamp.class,
			answer.getId()).toInstant();
	}

	@Test
	void 갱신된_지_10분을_넘긴_PENDING만_FAILED로_되돌린다() {
		User user = saveUser();
		Answer stale = saveNote(user, NoteStatus.PENDING, now.minus(Duration.ofMinutes(11)));
		Answer fresh = saveNote(user, NoteStatus.PENDING, now.minus(Duration.ofMinutes(9)));

		int recovered = scheduler.recover(now);

		assertThat(recovered).isGreaterThanOrEqualTo(1);
		assertThat(statusOf(stale)).isEqualTo("FAILED");
		assertThat(statusOf(fresh)).isEqualTo("PENDING");
	}

	@Test
	void 정확히_10분은_아직_갇힌_것으로_보지_않고_1초라도_넘으면_되돌린다() {
		User user = saveUser();
		Answer exactly = saveNote(user, NoteStatus.PENDING, now.minus(Duration.ofMinutes(10)));
		Answer over = saveNote(user, NoteStatus.PENDING, now.minus(Duration.ofMinutes(10)).minusSeconds(1));

		scheduler.recover(now);

		assertThat(statusOf(exactly)).isEqualTo("PENDING");
		assertThat(statusOf(over)).isEqualTo("FAILED");
	}

	@Test
	void 이미_끝난_노트는_오래됐어도_건드리지_않는다() {
		User user = saveUser();
		Instant old = now.minus(Duration.ofHours(3));
		Answer completed = saveNote(user, NoteStatus.COMPLETED, old);
		Answer failed = saveNote(user, NoteStatus.FAILED, old);

		scheduler.recover(now);

		assertThat(statusOf(completed)).isEqualTo("COMPLETED");
		assertThat(statusOf(failed)).isEqualTo("FAILED");
		// 건드리지 않았으므로 updated_at도 그대로다
		assertThat(updatedAtOf(completed)).isEqualTo(old);
	}

	@Test
	void 갇혔다가_풀린_노트를_재생성하면_updated_at이_갱신되어_바로_다시_되돌려지지_않는다() {
		User user = saveUser();
		Instant old = now.minus(Duration.ofMinutes(30));
		Answer answer = saveNote(user, NoteStatus.PENDING, old);
		scheduler.recover(now);
		assertThat(statusOf(answer)).isEqualTo("FAILED");

		// 사용자가 재생성: FAILED → PENDING이 되고 updated_at이 지금으로 갱신된다
		noteService.regenerate(user.getId(), answer.getId());

		assertThat(statusOf(answer)).isEqualTo("PENDING");
		assertThat(updatedAtOf(answer)).isAfter(old.plus(Duration.ofMinutes(20)));
		// 재생성 직후에 복구 작업이 돌아도 다시 FAILED가 되지 않는다
		scheduler.recover(Instant.now());
		assertThat(statusOf(answer)).isEqualTo("PENDING");
	}
}
