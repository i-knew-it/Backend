package com.example.iknewit.answer;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.example.iknewit.common.LevelType;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 제출 → 답변 수정 → 분석의 전체 흐름을 실제 커밋과 비동기 분석으로 검증한다(AnswerEditApiTest는 롤백되는 트랜잭션이라
 * 커밋 후 분석이 돌지 않는다). 특히 "옛 내용으로 돌던 분석이 수정 뒤에 늦게 끝나도 새 답변에 결과를 붙이지 못한다"는
 * 보장을 확인한다. 커밋된 데이터는 테스트가 끝나면 직접 지운다. 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
class AnswerEditFlowTest {

	private static final String OLD_CONTENT = "프로세스는 독립된 메모리 공간을 가진다";
	private static final String NEW_CONTENT = "프로세스는 메모리를 공유하지 않고 스레드는 공유한다";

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
	@MockitoBean
	AiFeedbackService aiFeedbackService;

	private final String tag = "EF-" + UUID.randomUUID().toString().substring(0, 8);
	private final List<String> createdUserIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		for (String userId : createdUserIds) {
			String answers = "(select id from answers where user_id = ?)";
			jdbcTemplate.update("delete from chat_messages where answer_id in " + answers, userId);
			jdbcTemplate.update("delete from ai_usage_logs where answer_id in " + answers, userId);
			jdbcTemplate.update("delete from answer_feedback_items where answer_id in " + answers, userId);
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
			.email("edit-flow-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("수정흐름")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		createdUserIds.add(user.getId());
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("수정 흐름 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		assignmentRepository.saveAndFlush(DailyQuestionAssignment.builder()
			.userId(user.getId()).questionId(question.getId())
			.assignedDate(LocalDate.now(ZoneId.of("Asia/Seoul"))).build());
		return new Setup(user, question);
	}

	private static FeedbackResult result(String reason) {
		return new FeedbackResult(List.of(new FeedbackItem(Judgment.CORRECT, "문장", reason)), new TokenUsage(800, 120));
	}

	// 조건이 될 때까지 최대 10초 기다린다
	private boolean waitUntil(java.util.function.BooleanSupplier condition) throws InterruptedException {
		for (int i = 0; i < 100; i++) {
			if (condition.getAsBoolean()) {
				return true;
			}
			Thread.sleep(100);
		}
		return condition.getAsBoolean();
	}

	private String statusOf(String answerId) {
		return jdbcTemplate.queryForObject("select feedback_status::text from answers where id = ?", String.class, answerId);
	}

	private List<String> reasons(String answerId) {
		return jdbcTemplate.queryForList("select reason from answer_feedback_items where answer_id = ? order by id",
			String.class, answerId);
	}

	private int usageLogs(String answerId) {
		return jdbcTemplate.queryForObject("select count(*) from ai_usage_logs where answer_id = ?", Integer.class, answerId);
	}

	@Test
	void 옛_내용으로_돌던_분석이_수정_뒤에_늦게_끝나도_새_답변에_결과를_붙이지_못한다() throws Exception {
		Setup setup = userWithTodayQuestion();
		CountDownLatch oldStarted = new CountDownLatch(1);
		CountDownLatch releaseOld = new CountDownLatch(1);
		CountDownLatch newStarted = new CountDownLatch(1);
		CountDownLatch releaseNew = new CountDownLatch(1);
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenAnswer(invocation -> {
			String answerContent = invocation.getArgument(2);
			// 두 분석 모두 테스트가 풀어 줄 때까지 기다린다(제때 풀리지 않으면 실패시킨다)
			boolean old = answerContent.equals(OLD_CONTENT);
			(old ? oldStarted : newStarted).countDown();
			if (!(old ? releaseOld : releaseNew).await(15, TimeUnit.SECONDS)) {
				throw new IllegalStateException("분석이 제때 풀리지 않았습니다.");
			}
			return result(old ? "옛 답변에 대한 항목" : "새 답변에 대한 항목");
		});

		AnswerResponse submitted = answerService.submit(setup.user().getId(),
			new AnswerRequest(setup.question().getId(), OLD_CONTENT));
		String answerId = submitted.answerId();
		assertThat(oldStarted.await(10, TimeUnit.SECONDS)).as("옛 분석이 시작돼야 한다").isTrue();

		// 옛 분석이 AI를 기다리는 동안 답변을 고친다 → 새 분석도 시작되어 AI를 기다린다
		answerService.edit(setup.user().getId(), answerId, NEW_CONTENT);
		assertThat(newStarted.await(10, TimeUnit.SECONDS)).as("새 분석이 시작돼야 한다").isTrue();

		// 새 분석이 아직 PENDING인 채로 옛 분석이 먼저 끝난다 → 결과는 버려지고(항목 없음, 상태 PENDING 그대로),
		// AI를 불렀으므로 사용량만 남는다. 시도 번호가 없으면 여기서 옛 항목이 새 답변에 붙고 COMPLETED가 된다
		releaseOld.countDown();
		assertThat(waitUntil(() -> usageLogs(answerId) == 1)).as("옛 분석의 사용량이 기록돼야 한다").isTrue();
		assertThat(statusOf(answerId)).isEqualTo("PENDING");
		assertThat(reasons(answerId)).isEmpty();

		// 새 분석이 끝나면 새 항목만 남는다
		releaseNew.countDown();
		assertThat(waitUntil(() -> statusOf(answerId).equals("COMPLETED"))).as("새 분석이 끝나야 한다").isTrue();
		assertThat(reasons(answerId)).containsExactly("새 답변에 대한 항목");
		assertThat(usageLogs(answerId)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("select content from answers where id = ?", String.class, answerId))
			.isEqualTo(NEW_CONTENT);
	}

	@Test
	void 분석이_실패한_답변을_고치면_새_분석이_돌고_재시도_횟수는_쓰지_않는다() throws Exception {
		Setup setup = userWithTodayQuestion();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenThrow(new AiFeedbackException("AI 호출 실패 시뮬레이션", new IllegalStateException(), null))
			.thenReturn(result("고친 답변에 대한 항목"));

		String answerId = answerService.submit(setup.user().getId(),
			new AnswerRequest(setup.question().getId(), OLD_CONTENT)).answerId();
		assertThat(waitUntil(() -> statusOf(answerId).equals("FAILED"))).as("첫 분석이 실패해야 한다").isTrue();
		String reasonSql = "select feedback_failure_reason::text from answers where id = ?";
		assertThat(jdbcTemplate.queryForObject(reasonSql, String.class, answerId)).isEqualTo("AI_UNAVAILABLE");

		answerService.edit(setup.user().getId(), answerId, NEW_CONTENT);

		assertThat(waitUntil(() -> statusOf(answerId).equals("COMPLETED"))).as("고친 답변의 분석이 끝나야 한다").isTrue();
		// 답변을 고치면 이전 실패 원인은 비워진다
		assertThat(jdbcTemplate.queryForObject(reasonSql, String.class, answerId)).isNull();
		assertThat(reasons(answerId)).containsExactly("고친 답변에 대한 항목");
		verify(aiFeedbackService, times(2)).analyze(anyString(), anyMap(), anyString());
		assertThat(jdbcTemplate.queryForObject("select feedback_retry_count from answers where id = ?", Integer.class, answerId))
			.isZero();
		assertThat(jdbcTemplate.queryForObject("select feedback_attempt from answers where id = ?", Integer.class, answerId))
			.isEqualTo(1);
	}
}
