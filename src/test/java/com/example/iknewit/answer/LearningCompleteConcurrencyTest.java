package com.example.iknewit.answer;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.ai.AiNoteService;
import com.example.iknewit.answer.dto.CompleteResponse;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserStreak;
import com.example.iknewit.user.UserStreakRepository;
import java.sql.Date;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 학습 완료가 동시에 와도 스트릭이 한 번만, 그리고 덮어써져 사라지지 않고 반영되는지 검증한다.
 * 서로 다른 트랜잭션이 필요해서 @Transactional을 쓰지 않고, 커밋된 데이터는 테스트가 끝나면 직접 지운다.
 * 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
class LearningCompleteConcurrencyTest {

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
	// 학습을 완료하면 노트 생성이 비동기로 시작되므로 실제 AI를 부르지 않도록 가짜로 바꾼다(null을 돌려줘서 노트는 FAILED가 된다)
	@MockitoBean
	AiNoteService aiNoteService;

	private final String tag = "LC-" + UUID.randomUUID().toString().substring(0, 8);
	private final List<String> createdUserIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		// 비동기로 돌던 노트 생성이 끝나기를 잠깐 기다린 뒤 지운다(진행 중인 생성이 지운 행을 갱신하지 않게)
		try {
			Thread.sleep(500);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		for (String userId : createdUserIds) {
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
		createdUserIds.clear();
	}

	private LocalDate today() {
		return LocalDate.now(ZoneId.of("Asia/Seoul"));
	}

	private User saveUser() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("lc-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("동시완료")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		createdUserIds.add(user.getId());
		streakRepository.saveAndFlush(UserStreak.builder().userId(user.getId()).build());
		return user;
	}

	// 피드백이 COMPLETED인 답변을 커밋해 둔다
	private Answer saveAnswer(User user, LocalDate date) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("동시 완료 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		Answer answer = answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(date).build());
		jdbcTemplate.update("update answers set feedback_status = 'COMPLETED'::feedback_status where id = ?", answer.getId());
		return answer;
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

	private int storedCurrent(User user) {
		return jdbcTemplate.queryForObject("select current_streak from user_streaks where user_id = ?", Integer.class, user.getId());
	}

	private LocalDate storedLast(User user) {
		Date last = jdbcTemplate.queryForObject("select last_learned_date from user_streaks where user_id = ?", Date.class, user.getId());
		return last == null ? null : last.toLocalDate();
	}

	@Test
	void 같은_답변을_동시에_여러_번_완료해도_모두_성공하고_스트릭은_한_번만_반영된다() throws Exception {
		for (int round = 0; round < 10; round++) {
			User user = saveUser();
			Answer answer = saveAnswer(user, today());
			List<Callable<CompleteResponse>> tasks = new ArrayList<>();
			for (int i = 0; i < 6; i++) {
				tasks.add(() -> completionService.complete(user.getId(), answer.getId()));
			}

			List<Outcome<CompleteResponse>> outcomes = race(tasks);

			assertThat(outcomes).as("%d번째 라운드: 오류 없이 처리", round + 1)
				.allSatisfy(o -> assertThat(o.error()).isNull());
			assertThat(outcomes).as("%d번째 라운드: 모든 응답이 같은 스트릭", round + 1)
				.allSatisfy(o -> assertThat(o.value().streak().current()).isEqualTo(1));
			assertThat(storedCurrent(user)).as("%d번째 라운드: 저장된 스트릭", round + 1).isEqualTo(1);
			assertThat(jdbcTemplate.queryForObject("select status::text from answers where id = ?", String.class, answer.getId()))
				.isEqualTo("COMPLETED");
		}
	}

	@Test
	void 어제와_오늘_답변을_동시에_완료해도_스트릭_갱신이_덮어써져_사라지지_않는다() throws Exception {
		for (int round = 0; round < 10; round++) {
			User user = saveUser();
			Answer yesterday = saveAnswer(user, today().minusDays(1));
			Answer todays = saveAnswer(user, today());
			List<Callable<CompleteResponse>> tasks = List.of(
				() -> completionService.complete(user.getId(), yesterday.getId()),
				() -> completionService.complete(user.getId(), todays.getId()));

			List<Outcome<CompleteResponse>> outcomes = race(tasks);

			assertThat(outcomes).as("%d번째 라운드: 오류 없이 처리", round + 1)
				.allSatisfy(o -> assertThat(o.error()).isNull());
			// 어느 쪽이 먼저 처리되든 마지막 학습일은 오늘이어야 한다. 갱신이 서로 덮어쓰면(마지막 학습일이 어제로 남는 등) 틀어진다.
			// (오늘이 먼저면 어제 답변은 반영되지 않아 1, 어제가 먼저면 2 — 순서에 따른 정상 결과)
			assertThat(storedLast(user)).as("%d번째 라운드: 마지막 학습일", round + 1).isEqualTo(today());
			assertThat(storedCurrent(user)).as("%d번째 라운드: 연속", round + 1).isBetween(1, 2);
			// 두 답변 모두 완료 상태가 된다
			Long completed = jdbcTemplate.queryForObject(
				"select count(*) from answers where user_id = ? and status = 'COMPLETED'::answer_status", Long.class, user.getId());
			assertThat(completed).isEqualTo(2L);
		}
	}
}
