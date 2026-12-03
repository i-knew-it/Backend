package com.example.iknewit.onboarding;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.onboarding.dto.FieldLevelRequest;
import com.example.iknewit.onboarding.dto.OnboardingRequest;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionService;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.question.dto.QuestionResponse;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserLevel;
import com.example.iknewit.user.UserLevelRepository;
import com.example.iknewit.user.UserRepository;
import java.time.LocalTime;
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

/**
 * 온보딩 완료와 오늘의 질문 배정이 동시에 와도 한 번만 처리되는지 검증한다. 서로 다른 트랜잭션이 필요해
 * @Transactional을 쓰지 않고, 커밋된 데이터는 테스트가 끝나면 직접 지운다. 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
class OnboardingQuestionConcurrencyTest {

	@Autowired
	OnboardingService onboardingService;
	@Autowired
	QuestionService questionService;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserLevelRepository userLevelRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	JdbcTemplate jdbcTemplate;

	private final String tag = "C-" + UUID.randomUUID().toString().substring(0, 8);
	private final List<String> createdUserIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		for (String userId : createdUserIds) {
			jdbcTemplate.update("delete from daily_question_assignments where user_id = ?", userId);
			jdbcTemplate.update("delete from user_levels where user_id = ?", userId);
			jdbcTemplate.update("delete from user_notification_settings where user_id = ?", userId);
			jdbcTemplate.update("delete from user_streaks where user_id = ?", userId);
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
		jdbcTemplate.update("delete from questions where concept_tag = ?", tag);
		createdUserIds.clear();
	}

	private User saveUser(boolean onboarded) {
		User user = User.builder()
			.email("conc-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("동시성"))
			.provider(AuthProvider.EMAIL)
			.build();
		if (onboarded) {
			user.completeOnboarding(null);
		}
		user = userRepository.saveAndFlush(user);
		createdUserIds.add(user.getId());
		return user;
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
	void 같은_사용자가_오늘의_질문을_동시에_요청해도_같은_질문_하나만_배정된다() throws Exception {
		for (int i = 0; i < 20; i++) {
			questionRepository.save(Question.builder().conceptTag(tag).difficulty(LevelType.BEGINNER)
				.source(QuestionSource.PRESET).content("동시성 질문 " + i).evaluationCriteria(Map.of()).build());
		}
		for (int round = 0; round < 10; round++) {
			User user = saveUser(true);
			userLevelRepository.saveAndFlush(UserLevel.builder()
				.userId(user.getId()).conceptTag(tag).level(LevelType.BEGINNER).build());
			List<Callable<QuestionResponse>> tasks = new ArrayList<>();
			for (int i = 0; i < 6; i++) {
				tasks.add(() -> questionService.getTodayQuestion(user.getId()));
			}

			List<Outcome<QuestionResponse>> outcomes = race(tasks);

			assertThat(outcomes).as("%d번째 라운드: 오류 없이 처리", round + 1)
				.allSatisfy(outcome -> assertThat(outcome.error()).isNull());
			assertThat(outcomes.stream().map(outcome -> outcome.value().id()).distinct())
				.as("%d번째 라운드: 모든 요청이 같은 질문", round + 1).hasSize(1);
			Long rows = jdbcTemplate.queryForObject(
				"select count(*) from daily_question_assignments where user_id = ?", Long.class, user.getId());
			assertThat(rows).as("%d번째 라운드: 배정 행", round + 1).isEqualTo(1L);
		}
	}

	@Test
	void 온보딩을_동시에_여러_번_요청해도_한_번만_완료된다() throws Exception {
		for (int round = 0; round < 10; round++) {
			User user = saveUser(false);
			OnboardingRequest request = new OnboardingRequest(
				List.of(new FieldLevelRequest("OS", LevelType.BEGINNER), new FieldLevelRequest("Java", LevelType.INTERMEDIATE)),
				LocalTime.of(9, 0), "Asia/Seoul");
			List<Callable<Boolean>> tasks = new ArrayList<>();
			for (int i = 0; i < 4; i++) {
				tasks.add(() -> {
					onboardingService.completeOnboarding(user.getId(), request);
					return true;
				});
			}

			List<Outcome<Boolean>> outcomes = race(tasks);

			long succeeded = outcomes.stream().filter(outcome -> outcome.error() == null).count();
			assertThat(succeeded).as("%d번째 라운드: 성공한 요청", round + 1).isEqualTo(1);
			// 나머지는 500이 아니라 "이미 완료"로 거절되어야 한다
			assertThat(outcomes.stream().filter(outcome -> outcome.error() != null))
				.as("%d번째 라운드: 실패한 요청", round + 1)
				.allSatisfy(outcome -> assertThat(outcome.error()).isInstanceOfSatisfying(ApiException.class,
					e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ONBOARDING_ALREADY_DONE)));
			assertThat(userLevelRepository.findByUserId(user.getId())).as("%d번째 라운드: 저장된 분야", round + 1).hasSize(2);
		}
	}
}
