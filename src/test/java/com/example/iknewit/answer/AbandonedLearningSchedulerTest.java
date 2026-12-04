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
import org.junit.jupiter.api.BeforeEach;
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
	AnswerCompletionService completionService;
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

	// 스케줄러는 DB 전체에서 이탈한 답변을 오래된 순으로 최대 100건 처리한다. 로컬 DB에 커밋된 다른 답변이 쌓여 있으면
	// 이 테스트가 만든 답변이 조회에서 밀릴 수 있어서, 같은 테스트 트랜잭션 안에서 다른 답변의 피드백 확인 시각을 비워
	// 이후에는 이 테스트가 만든 답변만 이탈 후보가 되게 한다(테스트가 끝나면 롤백되어 실제 데이터는 그대로다)
	@BeforeEach
	void isolateFromOtherAnswers() {
		jdbcTemplate.update("update answers set feedback_viewed_at = null where feedback_viewed_at is not null");
		entityManager.clear();
	}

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

	// ---------- 자동 완료 진입점: 잠금을 얻은 뒤 이탈 조건을 다시 확인한다 ----------

	@Test
	void 자동_완료는_잠금_뒤_확인_시각이_cutoff보다_이전일_때만_완료한다() {
		User user = saveUser();
		Instant cutoff = now.minus(Duration.ofMinutes(30));
		Answer unseen = saveAnswer(user, null);
		Answer recent = saveAnswer(user, Duration.ofMinutes(10));
		Answer exactly = saveAnswer(user, Duration.ofMinutes(30));
		Answer abandoned = saveAnswer(user, Duration.ofMinutes(31));

		assertThat(completionService.autoComplete(user.getId(), unseen.getId(), cutoff)).isFalse();
		assertThat(completionService.autoComplete(user.getId(), recent.getId(), cutoff)).isFalse();
		assertThat(completionService.autoComplete(user.getId(), exactly.getId(), cutoff)).isFalse();
		assertThat(completionService.autoComplete(user.getId(), abandoned.getId(), cutoff)).isTrue();

		assertThat(learningStatus(unseen)).isEqualTo("SUBMITTED");
		assertThat(learningStatus(recent)).isEqualTo("SUBMITTED");
		assertThat(learningStatus(exactly)).isEqualTo("SUBMITTED");
		assertThat(learningStatus(abandoned)).isEqualTo("COMPLETED");
		assertThat(noteRows(unseen) + noteRows(recent) + noteRows(exactly)).isZero();
		assertThat(noteRows(abandoned)).isEqualTo(1);
	}

	@Test
	void 대상을_고른_뒤_답변이_수정되어_확인_시각이_비워졌다면_자동_완료하지_않는다() {
		User user = saveUser();
		Instant cutoff = now.minus(Duration.ofMinutes(30));
		Answer answer = saveAnswer(user, Duration.ofHours(2), LocalDate.now(ZoneId.of("Asia/Seoul")));
		// 스케줄러가 이 답변을 대상으로 골랐다(확인한 지 2시간)
		assertThat(answerRepository.findAbandoned(FeedbackStatus.COMPLETED, AnswerStatus.COMPLETED, cutoff,
			org.springframework.data.domain.PageRequest.of(0, 100))).extracting(AnswerRepository.AbandonedAnswer::getId)
			.contains(answer.getId());

		// 완료하기 전에 사용자가 답변을 수정했고(확인 시각이 비워지고 피드백이 다시 PENDING), 새 피드백이 곧바로 끝났다
		jdbcTemplate.update("update answers set feedback_viewed_at = null where id = ?", answer.getId());
		entityManager.clear();

		// 피드백이 COMPLETED여도 이탈하지 않은 답변이라 완료하지 않는다
		assertThat(completionService.autoComplete(user.getId(), answer.getId(), cutoff)).isFalse();
		assertThat(learningStatus(answer)).isEqualTo("SUBMITTED");
		assertThat(noteRows(answer)).isZero();
		assertThat(events.stream(NoteRequested.class).count()).isZero();
	}

	@Test
	void 자동_완료는_이미_완료했거나_사라진_대상을_에러_없이_건너뛴다() {
		User user = saveUser();
		Instant cutoff = now.minus(Duration.ofMinutes(30));
		Answer done = saveAnswer(user, Duration.ofHours(2));
		jdbcTemplate.update("update answers set status = 'COMPLETED'::answer_status where id = ?", done.getId());
		Answer deleted = saveAnswer(user, Duration.ofHours(2));
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", deleted.getId());
		Answer feedbackFailed = saveAnswer(user, Duration.ofHours(2));
		jdbcTemplate.update("update answers set feedback_status = 'FAILED'::feedback_status where id = ?", feedbackFailed.getId());
		User withdrawn = saveUser();
		Answer ofWithdrawn = saveAnswer(withdrawn, Duration.ofHours(2));
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", withdrawn.getId());
		entityManager.clear();

		assertThat(completionService.autoComplete(user.getId(), done.getId(), cutoff)).isFalse();
		assertThat(completionService.autoComplete(user.getId(), deleted.getId(), cutoff)).isFalse();
		assertThat(completionService.autoComplete(user.getId(), feedbackFailed.getId(), cutoff)).isFalse();
		assertThat(completionService.autoComplete(withdrawn.getId(), ofWithdrawn.getId(), cutoff)).isFalse();
		// 남의 답변도 건너뛴다
		assertThat(completionService.autoComplete(user.getId(), ofWithdrawn.getId(), cutoff)).isFalse();
	}

	@Test
	void 사용자가_직접_누르는_완료는_확인_시각과_상관없이_그대로_동작한다() {
		User user = saveUser();
		// 피드백을 확인한 적 없는 답변(확인 시각 null)도, 방금 확인한 답변도 직접 완료할 수 있다
		Answer unseen = saveAnswer(user, null);
		Answer justViewed = saveAnswer(user, Duration.ofSeconds(5));

		completionService.complete(user.getId(), unseen.getId());
		completionService.complete(user.getId(), justViewed.getId());

		assertThat(learningStatus(unseen)).isEqualTo("COMPLETED");
		assertThat(learningStatus(justViewed)).isEqualTo("COMPLETED");
		assertThat(noteRows(unseen)).isEqualTo(1);
		assertThat(noteRows(justViewed)).isEqualTo(1);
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
