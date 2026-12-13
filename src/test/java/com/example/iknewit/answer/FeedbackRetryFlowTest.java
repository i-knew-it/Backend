package com.example.iknewit.answer;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.iknewit.ai.AiFeedbackException;
import com.example.iknewit.ai.AiFeedbackService;
import com.example.iknewit.ai.FeedbackItem;
import com.example.iknewit.ai.FeedbackResult;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.dto.AnswerRequest;
import com.example.iknewit.answer.dto.AnswerResponse;
import com.example.iknewit.answer.dto.FeedbackResponse;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.question.DailyQuestionAssignment;
import com.example.iknewit.question.DailyQuestionAssignmentRepository;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.Duration;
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
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 제출 → 분석 실패 → 재시도의 전체 흐름을 검증한다. 커밋 후(AFTER_COMMIT) 비동기로 도는 분석까지 봐야 해서
 * @Transactional을 쓰지 않고, 커밋된 데이터는 테스트가 끝나면 직접 지운다. 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
class FeedbackRetryFlowTest {

	private static final String CONTENT = "프로세스는 독립된 메모리 공간을 가진다";

	@Autowired
	AnswerService answerService;
	@Autowired
	AnswerFeedbackService feedbackService;
	@Autowired
	StaleFeedbackRecoveryScheduler staleScheduler;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	UserRepository userRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	DailyQuestionAssignmentRepository assignmentRepository;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@MockitoBean
	AiFeedbackService aiFeedbackService;

	private final String tag = "R-" + UUID.randomUUID().toString().substring(0, 8);
	private final List<String> createdUserIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		for (String userId : createdUserIds) {
			jdbcTemplate.update("delete from ai_usage_logs where answer_id in (select id from answers where user_id = ?)", userId);
			jdbcTemplate.update("delete from answer_feedback_items where answer_id in (select id from answers where user_id = ?)", userId);
			// 학습을 완료하면 스터디 카드가 생기고 카드가 answers를 참조하므로 먼저 지운다
			jdbcTemplate.update("delete from study_cards where user_id = ?", userId);
			jdbcTemplate.update("delete from answers where user_id = ?", userId);
			jdbcTemplate.update("delete from daily_question_assignments where user_id = ?", userId);
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
		jdbcTemplate.update("delete from questions where concept_tag = ?", tag);
		createdUserIds.clear();
	}

	private record Setup(User user, Question question) {
	}

	private Setup userWithTodayQuestion() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("retry-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("재시도")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		createdUserIds.add(user.getId());
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("재시도 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		assignmentRepository.saveAndFlush(DailyQuestionAssignment.builder()
			.userId(user.getId()).questionId(question.getId())
			.assignedDate(LocalDate.now(ZoneId.of("Asia/Seoul"))).build());
		return new Setup(user, question);
	}

	private AnswerResponse submit(Setup setup) {
		return answerService.submit(setup.user().getId(), new AnswerRequest(setup.question().getId(), CONTENT));
	}

	private static FeedbackResult success() {
		return new FeedbackResult(List.of(new FeedbackItem(Judgment.CORRECT, "독립된 메모리 공간", "정확합니다.")),
			new TokenUsage(800, 120));
	}

	private static AiFeedbackException callFailure() {
		return new AiFeedbackException("AI 호출 실패 시뮬레이션", new IllegalStateException(), null);
	}

	// 비동기 분석이 끝나 상태가 바뀔 때까지 최대 10초 기다린다
	private FeedbackStatus waitFor(String answerId, FeedbackStatus expected) throws InterruptedException {
		FeedbackStatus current = null;
		for (int i = 0; i < 100; i++) {
			current = answerRepository.findById(answerId).orElseThrow().getFeedbackStatus();
			if (current == expected) {
				return current;
			}
			Thread.sleep(100);
		}
		return current;
	}

	private int retryCount(String answerId) {
		return jdbcTemplate.queryForObject("select feedback_retry_count from answers where id = ?", Integer.class, answerId);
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

	private static FeedbackResult resultWith(String reason) {
		return new FeedbackResult(List.of(new FeedbackItem(Judgment.CORRECT, "문장", reason)), new TokenUsage(100, 50));
	}

	// 복구 작업이 하는 일과 같다: 이 답변의 PENDING을 FAILED로 되돌린다(다른 테스트·로컬 데이터를 건드리지 않게 이 행만)
	private void failPending(String answerId) {
		jdbcTemplate.update("update answers set feedback_status = 'FAILED'::feedback_status "
			+ "where id = ? and feedback_status = 'PENDING'", answerId);
	}

	private List<String> itemReasons(String answerId) {
		return jdbcTemplate.queryForList("select reason from answer_feedback_items where answer_id = ? order by id",
			String.class, answerId);
	}

	@Test
	void 아직_도는_이전_분석이_새_분석보다_먼저_성공해도_새_분석의_결과를_덮어쓰지_못한다() throws Exception {
		CountDownLatch aStarted = new CountDownLatch(1);
		CountDownLatch releaseA = new CountDownLatch(1);
		CountDownLatch bStarted = new CountDownLatch(1);
		CountDownLatch releaseB = new CountDownLatch(1);
		AtomicInteger calls = new AtomicInteger();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenAnswer(invocation -> {
			if (calls.incrementAndGet() == 1) {
				aStarted.countDown();
				releaseA.await(10, TimeUnit.SECONDS);
				return resultWith("이전 시도 A");
			}
			bStarted.countDown();
			releaseB.await(10, TimeUnit.SECONDS);
			return resultWith("새 시도 B");
		});
		Setup setup = userWithTodayQuestion();
		String userId = setup.user().getId();
		AnswerResponse submitted = submit(setup);
		assertThat(aStarted.await(10, TimeUnit.SECONDS)).as("A 분석 시작").isTrue();

		// A가 아직 도는 중에 복구가 FAILED로 되돌리고 사용자가 재시도해서 새 시도 B가 시작된다
		failPending(submitted.answerId());
		feedbackService.retry(userId, submitted.answerId());
		assertThat(bStarted.await(10, TimeUnit.SECONDS)).as("B 분석 시작").isTrue();

		// B가 아직 도는 중에 A가 먼저 성공한다: A의 결과가 저장되어 답변이 COMPLETED가 되면 안 된다
		// (토큰은 썼으므로 A의 사용량은 기록된다)
		releaseA.countDown();
		for (int i = 0; i < 100 && usageLogCount(submitted.answerId()) < 1; i++) {
			Thread.sleep(100);
		}
		assertThat(usageLogCount(submitted.answerId())).isEqualTo(1L);
		assertThat(answerRepository.findById(submitted.answerId()).orElseThrow().getFeedbackStatus())
			.isEqualTo(FeedbackStatus.PENDING);
		assertThat(itemReasons(submitted.answerId())).isEmpty();

		// B가 끝나면 B의 결과로 완료된다
		releaseB.countDown();
		assertThat(waitFor(submitted.answerId(), FeedbackStatus.COMPLETED)).isEqualTo(FeedbackStatus.COMPLETED);
		assertThat(itemReasons(submitted.answerId())).containsExactly("새 시도 B");
		assertThat(usageLogCount(submitted.answerId())).isEqualTo(2L);
	}

	@Test
	void 아직_도는_이전_분석이_늦게_실패해도_새_분석이_도는_동안_FAILED로_바꾸지_못한다() throws Exception {
		CountDownLatch aStarted = new CountDownLatch(1);
		CountDownLatch releaseA = new CountDownLatch(1);
		CountDownLatch bStarted = new CountDownLatch(1);
		CountDownLatch releaseB = new CountDownLatch(1);
		AtomicInteger calls = new AtomicInteger();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenAnswer(invocation -> {
			if (calls.incrementAndGet() == 1) {
				aStarted.countDown();
				releaseA.await(10, TimeUnit.SECONDS);
				// 토큰 사용량을 담은 실패: A의 실패 처리가 사용량 로그를 저장하게 해서, 그 로그를 보고 A의 처리가
				// 끝났음을 알 수 있게 한다(사용량 저장과 상태 전이 시도는 같은 트랜잭션이라 로그가 보이면 커밋까지 끝난 것)
				throw new AiFeedbackException("AI 응답 형식 오류 시뮬레이션", new IllegalStateException(), new TokenUsage(100, 50));
			}
			bStarted.countDown();
			releaseB.await(10, TimeUnit.SECONDS);
			return resultWith("새 시도 B");
		});
		Setup setup = userWithTodayQuestion();
		String userId = setup.user().getId();
		AnswerResponse submitted = submit(setup);
		assertThat(aStarted.await(10, TimeUnit.SECONDS)).as("A 분석 시작").isTrue();
		failPending(submitted.answerId());
		feedbackService.retry(userId, submitted.answerId());
		assertThat(bStarted.await(10, TimeUnit.SECONDS)).as("B 분석 시작").isTrue();

		// B가 도는 중에 A가 실패한다: 답변이 FAILED로 보이면 안 된다.
		// 시간을 재서 기다리지 않고, A의 실패 처리가 끝났다는 신호(A의 사용량 로그 커밋)를 기다린 뒤에 상태를 확인한다.
		// 그래야 A의 처리가 끝나기 전에 확인해서 버그를 놓치는 일이 없다. 이 확인이 끝난 뒤에만 B를 푼다
		releaseA.countDown();
		for (int i = 0; i < 100 && usageLogCount(submitted.answerId()) < 1; i++) {
			Thread.sleep(100);
		}
		assertThat(usageLogCount(submitted.answerId())).as("A의 실패 처리 완료 신호").isEqualTo(1L);
		assertThat(answerRepository.findById(submitted.answerId()).orElseThrow().getFeedbackStatus())
			.isEqualTo(FeedbackStatus.PENDING);

		// B가 끝나면 정상적으로 완료된다
		releaseB.countDown();
		assertThat(waitFor(submitted.answerId(), FeedbackStatus.COMPLETED)).isEqualTo(FeedbackStatus.COMPLETED);
		assertThat(itemReasons(submitted.answerId())).containsExactly("새 시도 B");
		assertThat(usageLogCount(submitted.answerId())).isEqualTo(2L);
	}

	private long usageLogCount(String answerId) {
		return jdbcTemplate.queryForObject("select count(*) from ai_usage_logs where answer_id = ?", Long.class, answerId);
	}

	@Test
	void 분석이_끊겨_PENDING에_갇힌_답변도_복구_후_재시도로_완료된다() throws Exception {
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenReturn(success());
		Setup setup = userWithTodayQuestion();
		String userId = setup.user().getId();
		// 서버가 커밋 직후 죽어 분석 신호가 사라진 상황: 답변은 PENDING으로 저장됐지만 분석은 시작된 적이 없다
		Answer stranded = answerRepository.saveAndFlush(Answer.builder()
			.userId(userId).questionId(setup.question().getId()).content(CONTENT)
			.answeredDate(LocalDate.now(ZoneId.of("Asia/Seoul"))).build());
		jdbcTemplate.update("update answers set feedback_requested_at = ? where id = ?",
			java.sql.Timestamp.from(Instant.now().minus(Duration.ofMinutes(30))), stranded.getId());
		// 재시도는 FAILED만 허용하므로 복구 전에는 갇혀 있다.
		// (주기 작업은 build.gradle의 test 설정으로 꺼져 있어서, 아래에서 직접 호출하기 전에는 상태를 바꾸지 않는다)
		assertThatThrownBy(() -> feedbackService.retry(userId, stranded.getId()))
			.isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FEEDBACK_NOT_RETRYABLE));

		staleScheduler.recover(Instant.now());
		assertThat(answerRepository.findById(stranded.getId()).orElseThrow().getFeedbackStatus())
			.isEqualTo(FeedbackStatus.FAILED);
		FeedbackResponse retried = feedbackService.retry(userId, stranded.getId());

		assertThat(retried.remainingRetries()).isEqualTo(2);
		assertThat(waitFor(stranded.getId(), FeedbackStatus.COMPLETED)).isEqualTo(FeedbackStatus.COMPLETED);
		assertThat(feedbackService.getFeedback(userId, stranded.getId()).items()).hasSize(1);
		verify(aiFeedbackService, times(1)).analyze(anyString(), anyMap(), anyString());
	}

	@Test
	void 첫_분석이_실패해도_재시도하면_성공해서_COMPLETED가_된다() throws Exception {
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenThrow(callFailure())
			.thenReturn(success());
		Setup setup = userWithTodayQuestion();
		AnswerResponse submitted = submit(setup);
		assertThat(waitFor(submitted.answerId(), FeedbackStatus.FAILED)).isEqualTo(FeedbackStatus.FAILED);

		FeedbackResponse retried = feedbackService.retry(setup.user().getId(), submitted.answerId());

		assertThat(retried.feedbackStatus()).isEqualTo(FeedbackStatus.PENDING);
		assertThat(retried.remainingRetries()).isEqualTo(2);
		assertThat(waitFor(submitted.answerId(), FeedbackStatus.COMPLETED)).isEqualTo(FeedbackStatus.COMPLETED);
		FeedbackResponse feedback = feedbackService.getFeedback(setup.user().getId(), submitted.answerId());
		assertThat(feedback.feedbackStatus()).isEqualTo(FeedbackStatus.COMPLETED);
		assertThat(feedback.items()).hasSize(1);
		assertThat(feedback.remainingRetries()).isEqualTo(2);
		verify(aiFeedbackService, times(2)).analyze(anyString(), anyMap(), anyString());
	}

	@Test
	void 계속_실패하면_3번까지만_재시도하고_그_뒤는_한도_초과다() throws Exception {
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenThrow(callFailure());
		Setup setup = userWithTodayQuestion();
		String userId = setup.user().getId();
		AnswerResponse submitted = submit(setup);
		assertThat(waitFor(submitted.answerId(), FeedbackStatus.FAILED)).isEqualTo(FeedbackStatus.FAILED);

		for (int attempt = 1; attempt <= 3; attempt++) {
			FeedbackResponse retried = feedbackService.retry(userId, submitted.answerId());
			assertThat(retried.remainingRetries()).as("%d번째 재시도 뒤 남은 횟수", attempt).isEqualTo(3 - attempt);
			assertThat(waitFor(submitted.answerId(), FeedbackStatus.FAILED)).isEqualTo(FeedbackStatus.FAILED);
		}

		assertThatThrownBy(() -> feedbackService.retry(userId, submitted.answerId()))
			.isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FEEDBACK_RETRY_LIMIT_EXCEEDED));
		assertThat(retryCount(submitted.answerId())).isEqualTo(3);
		// 최초 1회 + 재시도 3회만 AI를 호출했다(한도 초과 요청은 호출하지 않는다)
		verify(aiFeedbackService, times(4)).analyze(anyString(), anyMap(), anyString());
	}

	@Test
	void 같은_답변을_동시에_재시도해도_한_번만_시작된다() throws Exception {
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenThrow(callFailure())
			.thenReturn(success());
		Setup setup = userWithTodayQuestion();
		String userId = setup.user().getId();
		AnswerResponse submitted = submit(setup);
		assertThat(waitFor(submitted.answerId(), FeedbackStatus.FAILED)).isEqualTo(FeedbackStatus.FAILED);

		List<Callable<FeedbackResponse>> tasks = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			tasks.add(() -> feedbackService.retry(userId, submitted.answerId()));
		}
		List<Outcome<FeedbackResponse>> outcomes = race(tasks);

		assertThat(outcomes.stream().filter(o -> o.error() == null).count()).as("성공한 재시도 요청").isEqualTo(1);
		// 나머지는 500이 아니라 "지금은 재시도할 수 없음"으로 거절되어야 한다
		assertThat(outcomes.stream().filter(o -> o.error() != null))
			.allSatisfy(o -> assertThat(o.error()).isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FEEDBACK_NOT_RETRYABLE)));
		assertThat(waitFor(submitted.answerId(), FeedbackStatus.COMPLETED)).isEqualTo(FeedbackStatus.COMPLETED);
		assertThat(retryCount(submitted.answerId())).isEqualTo(1);
		// 최초 1회 + 재시도 1회, AI 호출이 겹치지 않는다
		verify(aiFeedbackService, times(2)).analyze(anyString(), anyMap(), anyString());
		Long items = jdbcTemplate.queryForObject(
			"select count(*) from answer_feedback_items where answer_id = ?", Long.class, submitted.answerId());
		assertThat(items).isEqualTo(1L);
	}
}
