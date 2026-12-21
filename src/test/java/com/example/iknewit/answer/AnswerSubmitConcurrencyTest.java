package com.example.iknewit.answer;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.example.iknewit.ai.AiFeedbackException;
import com.example.iknewit.ai.AiFeedbackService;
import com.example.iknewit.ai.FeedbackItem;
import com.example.iknewit.ai.FeedbackResult;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.dto.AnswerRequest;
import com.example.iknewit.answer.dto.AnswerResponse;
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
 * 답변 제출의 동시성과 "AI 실패가 답변 저장을 되돌리지 않는다"는 약속을 검증한다.
 * 커밋 후(AFTER_COMMIT) 비동기로 도는 분석을 확인해야 해서 @Transactional을 쓰지 않고,
 * 커밋된 데이터는 테스트가 끝나면 직접 지운다. 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
class AnswerSubmitConcurrencyTest {

	private static final String CONTENT = "프로세스는 독립된 메모리 공간을 가진다";

	@Autowired
	AnswerService answerService;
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
	// 실제 AI는 호출하지 않고 가짜로 바꿔서 성공·실패 상황을 만든다
	@MockitoBean
	AiFeedbackService aiFeedbackService;

	private final String tag = "S-" + UUID.randomUUID().toString().substring(0, 8);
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

	// 사용자 1명과 오늘 그 사용자에게 배정된 질문 1개를 커밋해 둔다
	private Setup userWithTodayQuestion() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("sub-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("제출"))
			.provider(AuthProvider.EMAIL)
			.timezone("Asia/Seoul")
			.build());
		createdUserIds.add(user.getId());
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("동시성 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		assignmentRepository.saveAndFlush(DailyQuestionAssignment.builder()
			.userId(user.getId()).questionId(question.getId())
			.assignedDate(LocalDate.now(ZoneId.of("Asia/Seoul"))).build());
		return new Setup(user, question);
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

	// 비동기 분석이 끝나 상태가 바뀔 때까지 최대 10초 기다린다
	private FeedbackStatus waitForFeedbackStatus(String answerId, FeedbackStatus expected) throws InterruptedException {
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

	@Test
	void 같은_사용자가_동시에_제출해도_답변은_한_건만_저장된다() throws Exception {
		for (int round = 0; round < 10; round++) {
			Setup setup = userWithTodayQuestion();
			AnswerRequest request = new AnswerRequest(setup.question().getId(), CONTENT);
			List<Callable<AnswerResponse>> tasks = new ArrayList<>();
			for (int i = 0; i < 6; i++) {
				tasks.add(() -> answerService.submit(setup.user().getId(), request));
			}

			List<Outcome<AnswerResponse>> outcomes = race(tasks);

			assertThat(outcomes.stream().filter(o -> o.error() == null).count())
				.as("%d번째 라운드: 성공한 요청", round + 1).isEqualTo(1);
			// 나머지는 500이 아니라 "오늘 이미 제출"로 거절되어야 한다
			assertThat(outcomes.stream().filter(o -> o.error() != null))
				.as("%d번째 라운드: 실패한 요청", round + 1)
				.allSatisfy(o -> assertThat(o.error()).isInstanceOfSatisfying(ApiException.class,
					e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ALREADY_ANSWERED_TODAY)));
			Long rows = jdbcTemplate.queryForObject(
				"select count(*) from answers where user_id = ?", Long.class, setup.user().getId());
			assertThat(rows).as("%d번째 라운드: 저장된 답변", round + 1).isEqualTo(1L);
		}
	}

	@Test
	void AI_분석이_실패해도_답변은_저장된_채_FAILED가_된다() throws Exception {
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenThrow(new AiFeedbackException("AI 호출 실패 시뮬레이션", new IllegalStateException(), null));
		Setup setup = userWithTodayQuestion();

		AnswerResponse response = answerService.submit(setup.user().getId(),
			new AnswerRequest(setup.question().getId(), CONTENT));

		// 응답은 분석 결과와 무관하게 PENDING으로 즉시 나간다
		assertThat(response.feedbackStatus()).isEqualTo(FeedbackStatus.PENDING);
		assertThat(waitForFeedbackStatus(response.answerId(), FeedbackStatus.FAILED)).isEqualTo(FeedbackStatus.FAILED);
		Answer saved = answerRepository.findById(response.answerId()).orElseThrow();
		assertThat(saved.getContent()).isEqualTo(CONTENT);
		assertThat(saved.getStatus()).isEqualTo(AnswerStatus.SUBMITTED);
	}

	@Test
	void AI_분석이_성공하면_제출_뒤_COMPLETED가_된다() throws Exception {
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenReturn(new FeedbackResult(
			List.of(new FeedbackItem(Judgment.CORRECT, "독립된 메모리 공간", "정확합니다.")), new TokenUsage(800, 120)));
		Setup setup = userWithTodayQuestion();

		AnswerResponse response = answerService.submit(setup.user().getId(),
			new AnswerRequest(setup.question().getId(), CONTENT));

		// 응답은 분석 결과와 무관하게 PENDING으로 즉시 나가고, 분석은 커밋 뒤 비동기로 끝난다
		assertThat(response.feedbackStatus()).isEqualTo(FeedbackStatus.PENDING);
		assertThat(waitForFeedbackStatus(response.answerId(), FeedbackStatus.COMPLETED)).isEqualTo(FeedbackStatus.COMPLETED);
		Long items = jdbcTemplate.queryForObject(
			"select count(*) from answer_feedback_items where answer_id = ?", Long.class, response.answerId());
		assertThat(items).isEqualTo(1L);
	}
}
