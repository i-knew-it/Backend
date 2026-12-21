package com.example.iknewit.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.iknewit.ai.AiFeedbackException;
import com.example.iknewit.ai.AiNoteService;
import com.example.iknewit.ai.NoteResult;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerCompletionService;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.answer.dto.CompleteResponse;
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
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 학습 완료 → 노트 생성의 전체 흐름을 실제 커밋과 비동기 생성으로 검증한다(NoteApiTest 등은 롤백되는 트랜잭션이라
 * 커밋 후 생성이 돌지 않는다). AI는 가짜(AiNoteService)로 대체한다. 커밋된 데이터는 테스트가 끝나면 직접 지운다.
 * 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
class NoteFlowTest {

	private static final String NOTE_CONTENT = "## 프로세스와 스레드\n날짜: 2026-12-03 | 분야: OS | 수준: BEGINNER";

	@Autowired
	AnswerCompletionService completionService;
	@Autowired
	NoteService noteService;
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
	@MockitoBean
	AiNoteService aiNoteService;

	private final String tag = "NF-" + UUID.randomUUID().toString().substring(0, 8);
	private final List<String> userIds = new ArrayList<>();

	@AfterEach
	void cleanUp() throws InterruptedException {
		// 진행 중이던 비동기 생성이 끝나기를 기다린 뒤 지운다(지운 행을 생성이 갱신하지 않게)
		Thread.sleep(500);
		for (String userId : userIds) {
			String answers = "(select id from answers where user_id = ?)";
			jdbcTemplate.update("delete from learning_notes where answer_id in " + answers, userId);
			jdbcTemplate.update("delete from ai_usage_logs where answer_id in " + answers, userId);
			// 학습을 완료하면 스터디 카드가 생기고 카드가 answers를 참조하므로 먼저 지운다
			jdbcTemplate.update("delete from study_cards where user_id = ?", userId);
			jdbcTemplate.update("delete from answers where user_id = ?", userId);
			jdbcTemplate.update("delete from user_streaks where user_id = ?", userId);
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
		jdbcTemplate.update("delete from questions where concept_tag = ?", tag);
		userIds.clear();
	}

	private LocalDate today() {
		return LocalDate.now(ZoneId.of("Asia/Seoul"));
	}

	private User saveUser() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("nf-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("노트흐름")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		userIds.add(user.getId());
		streakRepository.saveAndFlush(UserStreak.builder().userId(user.getId()).build());
		return user;
	}

	// 피드백이 COMPLETED이고 아직 학습을 완료하지 않은 오늘의 답변을 커밋해 둔다
	private Answer saveAnswer(User user) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("노트 흐름 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		Answer answer = answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(today()).build());
		jdbcTemplate.update("update answers set feedback_status = 'COMPLETED'::feedback_status where id = ?", answer.getId());
		return answer;
	}

	// 조건이 될 때까지 최대 10초 기다린다
	private boolean waitUntil(BooleanSupplier condition) throws InterruptedException {
		for (int i = 0; i < 100; i++) {
			if (condition.getAsBoolean()) {
				return true;
			}
			Thread.sleep(100);
		}
		return condition.getAsBoolean();
	}

	private String noteStatus(Answer answer) {
		List<String> statuses = jdbcTemplate.queryForList("select status::text from learning_notes where answer_id = ?",
			String.class, answer.getId());
		return statuses.isEmpty() ? null : statuses.get(0);
	}

	private int noteRows(Answer answer) {
		return jdbcTemplate.queryForObject("select count(*) from learning_notes where answer_id = ?", Integer.class,
			answer.getId());
	}

	private int noteUsageLogs(Answer answer) {
		return jdbcTemplate.queryForObject("select count(*) from ai_usage_logs where answer_id = ? and feature = 'NOTE'::ai_feature",
			Integer.class, answer.getId());
	}

	private record Outcome<T>(T value, Throwable error) {
	}

	// 모든 작업을 같은 순간에 시작시키고 결과를 입력 순서대로 돌려준다
	private <T> List<Outcome<T>> race(List<Callable<T>> tasks) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
		CountDownLatch ready = new CountDownLatch(tasks.size());
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<Outcome<T>>> futures = new ArrayList<>();
			for (Callable<T> task : tasks) {
				futures.add(pool.submit(() -> {
					ready.countDown();
					start.await();
					try {
						return new Outcome<>(task.call(), null);
					} catch (Throwable t) {
						return new Outcome<>(null, t);
					}
				}));
			}
			ready.await();
			start.countDown();
			List<Outcome<T>> outcomes = new ArrayList<>();
			for (Future<Outcome<T>> future : futures) {
				outcomes.add(future.get(30, TimeUnit.SECONDS));
			}
			return outcomes;
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	void 학습을_완료하면_PENDING_노트가_바로_생기고_비동기_생성이_끝나면_COMPLETED가_된다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		when(aiNoteService.generate(anyString(), anyString())).thenAnswer(invocation -> {
			started.countDown();
			if (!release.await(15, TimeUnit.SECONDS)) {
				throw new IllegalStateException("생성이 제때 풀리지 않았습니다.");
			}
			return new NoteResult(NOTE_CONTENT, new TokenUsage(900, 600));
		});

		completionService.complete(user.getId(), answer.getId());

		// 완료 응답이 돌아온 시점에 노트 행은 이미 PENDING으로 있고, 생성은 AI를 기다리는 중이다(완료가 생성을 기다리지 않는다)
		assertThat(noteStatus(answer)).isEqualTo("PENDING");
		assertThat(started.await(10, TimeUnit.SECONDS)).as("커밋 뒤 비동기 생성이 시작돼야 한다").isTrue();
		assertThat(noteStatus(answer)).isEqualTo("PENDING");

		release.countDown();
		assertThat(waitUntil(() -> "COMPLETED".equals(noteStatus(answer)))).as("생성이 끝나야 한다").isTrue();
		assertThat(jdbcTemplate.queryForObject("select content from learning_notes where answer_id = ?", String.class,
			answer.getId())).isEqualTo(NOTE_CONTENT);
		assertThat(noteUsageLogs(answer)).isEqualTo(1);
	}

	@Test
	void 같은_답변을_동시에_여러_번_완료해도_노트는_하나만_만들어지고_AI도_한_번만_부른다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, new TokenUsage(900, 600)));
		List<Callable<CompleteResponse>> tasks = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			tasks.add(() -> completionService.complete(user.getId(), answer.getId()));
		}

		List<Outcome<CompleteResponse>> outcomes = race(tasks);

		assertThat(outcomes).allSatisfy(outcome -> assertThat(outcome.error()).isNull());
		assertThat(waitUntil(() -> "COMPLETED".equals(noteStatus(answer)))).isTrue();
		// 다른 비동기 생성이 늦게 시작되는 일이 없는지 잠시 더 기다려 본다
		Thread.sleep(500);
		assertThat(noteRows(answer)).isEqualTo(1);
		verify(aiNoteService, times(1)).generate(anyString(), anyString());
		assertThat(noteUsageLogs(answer)).isEqualTo(1);
	}

	@Test
	void 명시적_완료와_이탈_자동_완료가_동시에_와도_노트는_하나만_만들어진다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		// 한 시간 전에 피드백을 확인하고 떠난 답변이라 자동 완료 대상이다
		jdbcTemplate.update("update answers set feedback_viewed_at = ? where id = ?",
			Timestamp.from(Instant.now().minusSeconds(3600)), answer.getId());
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, new TokenUsage(900, 600)));

		// 스케줄러 전체 스캔(abandonedScheduler.complete)은 로컬 DB의 다른 답변까지 완료 처리하므로 쓰지 않고, 스케줄러가 대상마다
		// 부르는 것과 같은 자동 완료 진입점을 이 픽스처의 사용자·답변에만 호출한다(조회 경로는 AbandonedLearningSchedulerTest가 검증한다)
		Instant cutoff = Instant.now().minusSeconds(1800);
		List<Outcome<Object>> outcomes = race(List.of(
			() -> completionService.complete(user.getId(), answer.getId()),
			() -> completionService.autoComplete(user.getId(), answer.getId(), cutoff),
			() -> completionService.complete(user.getId(), answer.getId()),
			() -> completionService.autoComplete(user.getId(), answer.getId(), cutoff)));

		assertThat(outcomes).allSatisfy(outcome -> assertThat(outcome.error()).isNull());
		assertThat(waitUntil(() -> "COMPLETED".equals(noteStatus(answer)))).isTrue();
		Thread.sleep(500);
		assertThat(noteRows(answer)).isEqualTo(1);
		verify(aiNoteService, times(1)).generate(anyString(), anyString());
		// 스트릭도 한 번만 반영된다
		assertThat(jdbcTemplate.queryForObject("select current_streak from user_streaks where user_id = ?", Integer.class,
			user.getId())).isEqualTo(1);
	}

	@Test
	void 노트_생성이_실패해도_학습_완료와_스트릭은_그대로이고_노트는_FAILED로_남는다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		when(aiNoteService.generate(anyString(), anyString()))
			.thenThrow(new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException(), null));

		CompleteResponse response = completionService.complete(user.getId(), answer.getId());

		// 완료 응답은 정상이다
		assertThat(response.status().name()).isEqualTo("COMPLETED");
		assertThat(response.streak().current()).isEqualTo(1);
		assertThat(waitUntil(() -> "FAILED".equals(noteStatus(answer)))).as("노트는 FAILED로 남아야 한다").isTrue();
		// 노트가 실패해도 학습 상태와 스트릭은 이미 반영된 채로 남는다
		assertThat(jdbcTemplate.queryForObject("select status::text from answers where id = ?", String.class, answer.getId()))
			.isEqualTo("COMPLETED");
		assertThat(jdbcTemplate.queryForObject("select current_streak from user_streaks where user_id = ?", Integer.class,
			user.getId())).isEqualTo(1);
	}

	@Test
	void 실패한_노트를_재생성하면_다시_생성되어_COMPLETED가_된다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		when(aiNoteService.generate(anyString(), anyString()))
			.thenThrow(new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException(), null))
			.thenReturn(new NoteResult(NOTE_CONTENT, new TokenUsage(900, 600)));
		completionService.complete(user.getId(), answer.getId());
		assertThat(waitUntil(() -> "FAILED".equals(noteStatus(answer)))).isTrue();

		noteService.regenerate(user.getId(), answer.getId());

		assertThat(waitUntil(() -> "COMPLETED".equals(noteStatus(answer)))).as("재생성이 끝나야 한다").isTrue();
		assertThat(jdbcTemplate.queryForObject("select content from learning_notes where answer_id = ?", String.class,
			answer.getId())).isEqualTo(NOTE_CONTENT);
		verify(aiNoteService, times(2)).generate(anyString(), anyString());
	}
}
