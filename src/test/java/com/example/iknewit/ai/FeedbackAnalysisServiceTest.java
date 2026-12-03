package com.example.iknewit.ai;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.answer.FeedbackStatus;
import com.example.iknewit.answer.Judgment;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 분석 결과가 DB에 제대로 남는지(피드백 항목, 사용량 로그, 상태) 검증한다. 실제 AI는 호출하지 않고 가짜로 바꾼다.
 * 결과 저장이 자기 트랜잭션에서 커밋되는 것까지 봐야 해서 @Transactional을 쓰지 않고, 커밋된 데이터는 직접 지운다.
 * 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
class FeedbackAnalysisServiceTest {

	private static final String ANSWER_CONTENT = "스레드는 메모리를 공유합니다. 프로세스는 독립입니다.";

	@Autowired
	FeedbackAnalysisService service;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	UserRepository userRepository;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@MockitoBean
	AiFeedbackService aiFeedbackService;

	private final String tag = "F-" + UUID.randomUUID().toString().substring(0, 8);
	private final List<String> userIds = new ArrayList<>();
	private final List<String> answerIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		for (String answerId : answerIds) {
			jdbcTemplate.update("delete from ai_usage_logs where answer_id = ?", answerId);
			jdbcTemplate.update("delete from answer_feedback_items where answer_id = ?", answerId);
			jdbcTemplate.update("delete from answers where id = ?", answerId);
		}
		for (String userId : userIds) {
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
		jdbcTemplate.update("delete from questions where concept_tag = ?", tag);
		answerIds.clear();
		userIds.clear();
	}

	private Answer savedAnswer() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("fa-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("분석")).provider(AuthProvider.EMAIL).build());
		userIds.add(user.getId());
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("프로세스와 스레드의 차이는?")
			.evaluationCriteria(Map.of("mustInclude", List.of("메모리 독립성"))).build());
		Answer answer = answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content(ANSWER_CONTENT)
			.answeredDate(LocalDate.now()).build());
		answerIds.add(answer.getId());
		return answer;
	}

	private FeedbackStatus statusOf(Answer answer) {
		return answerRepository.findById(answer.getId()).orElseThrow().getFeedbackStatus();
	}

	private String failureReasonOf(Answer answer) {
		return jdbcTemplate.queryForObject("select feedback_failure_reason::text from answers where id = ?",
			String.class, answer.getId());
	}

	private List<Map<String, Object>> items(Answer answer) {
		return jdbcTemplate.queryForList("select judgment::text as judgment, target_text, reason "
			+ "from answer_feedback_items where answer_id = ? order by id", answer.getId());
	}

	private List<Map<String, Object>> usageLogs(Answer answer) {
		return jdbcTemplate.queryForList("select feature::text as feature, prompt_tokens, completion_tokens, "
			+ "estimated_cost_usd from ai_usage_logs where answer_id = ?", answer.getId());
	}

	@Test
	void 성공하면_피드백_항목과_사용량을_저장하고_COMPLETED가_된다() {
		Answer answer = savedAnswer();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenReturn(new FeedbackResult(List.of(
			new FeedbackItem(Judgment.CORRECT, "스레드는 메모리를 공유합니다", "정확합니다."),
			new FeedbackItem(Judgment.MISSING, null, "컨텍스트 스위칭 설명이 없습니다."),
			new FeedbackItem(Judgment.WRONG, "프로세스는 독립입니다", "보충이 필요합니다.")),
			new TokenUsage(1000, 500)));

		service.analyze(answer.getId(), 0);

		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.COMPLETED);
		// AI가 돌려준 순서 그대로 저장된다
		assertThat(items(answer)).extracting(row -> row.get("judgment")).containsExactly("CORRECT", "MISSING", "WRONG");
		assertThat(items(answer).get(0)).containsEntry("target_text", "스레드는 메모리를 공유합니다")
			.containsEntry("reason", "정확합니다.");
		assertThat(items(answer).get(1)).containsEntry("target_text", null);
		assertThat(usageLogs(answer)).hasSize(1);
		Map<String, Object> usage = usageLogs(answer).get(0);
		assertThat(usage).containsEntry("feature", "FEEDBACK").containsEntry("prompt_tokens", 1000)
			.containsEntry("completion_tokens", 500);
		// 설정 단가(입력 0.10, 출력 0.50 / 1M 토큰): (1000 × 0.10 + 500 × 0.50) / 1M = 0.00035
		assertThat((java.math.BigDecimal) usage.get("estimated_cost_usd")).isEqualByComparingTo("0.000350");
	}

	@Test
	void AI에는_질문_채점기준_답변_텍스트만_넘긴다() {
		Answer answer = savedAnswer();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenReturn(new FeedbackResult(List.of(new FeedbackItem(Judgment.UNCERTAIN, null, "보류")), null));

		service.analyze(answer.getId(), 0);

		verify(aiFeedbackService).analyze(eq("프로세스와 스레드의 차이는?"),
			eq(Map.of("mustInclude", List.of("메모리 독립성"))), eq(ANSWER_CONTENT));
	}

	@Test
	void 응답에_토큰_정보가_없으면_사용량_로그는_남기지_않는다() {
		Answer answer = savedAnswer();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenReturn(new FeedbackResult(List.of(new FeedbackItem(Judgment.UNCERTAIN, null, "보류")), null));

		service.analyze(answer.getId(), 0);

		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.COMPLETED);
		assertThat(usageLogs(answer)).isEmpty();
	}

	@Test
	void 응답_형식_오류면_FAILED로_남기고_이미_쓴_토큰은_기록한다() {
		Answer answer = savedAnswer();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenThrow(new AiFeedbackException("AI 응답 형식이 올바르지 않습니다.", null, new TokenUsage(1200, 40)));

		service.analyze(answer.getId(), 0);

		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.FAILED);
		// 토큰을 썼다면 호출은 성공했는데 응답을 쓸 수 없는 것이다
		assertThat(failureReasonOf(answer)).isEqualTo("AI_RESPONSE_INVALID");
		assertThat(items(answer)).isEmpty();
		assertThat(usageLogs(answer)).hasSize(1);
		assertThat(usageLogs(answer).get(0)).containsEntry("prompt_tokens", 1200).containsEntry("completion_tokens", 40);
		// 답변은 보존된다
		assertThat(answerRepository.findById(answer.getId()).orElseThrow().getContent()).isEqualTo(ANSWER_CONTENT);
	}

	@Test
	void 호출_자체가_실패하면_FAILED로_남기고_사용량은_기록하지_않는다() {
		Answer answer = savedAnswer();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenThrow(new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException(), null));

		service.analyze(answer.getId(), 0);

		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.FAILED);
		assertThat(failureReasonOf(answer)).isEqualTo("AI_UNAVAILABLE");
		assertThat(items(answer)).isEmpty();
		assertThat(usageLogs(answer)).isEmpty();
		assertThat(answerRepository.findById(answer.getId()).orElseThrow().getContent()).isEqualTo(ANSWER_CONTENT);
	}

	@Test
	void 성공하면_실패_원인은_없다() {
		Answer answer = savedAnswer();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenReturn(new FeedbackResult(List.of(new FeedbackItem(Judgment.UNCERTAIN, null, "보류")), null));

		service.analyze(answer.getId(), 0);

		assertThat(failureReasonOf(answer)).isNull();
	}


	@Test
	void 실패_로그에는_원인_예외의_클래스_이름만_남기고_메시지는_남기지_않는다() {
		Logger logger = (Logger) LoggerFactory.getLogger(FeedbackAnalysisService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			Answer answer = savedAnswer();
			// 원인 예외의 메시지에 비밀 값이 들어 있는 상황 (예: 요청·응답 본문, 키)
			IllegalStateException cause = new IllegalStateException("비밀-키-또는-본문", new java.io.IOException("더-깊은-비밀"));
			when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
				.thenThrow(new AiFeedbackException("AI 호출에 실패했습니다.", cause, null));

			service.analyze(answer.getId(), 0);

			String logged = appender.list.stream().map(ILoggingEvent::getFormattedMessage).reduce("", String::concat);
			assertThat(logged).contains("IllegalStateException <- IOException");
			assertThat(logged).doesNotContain("비밀-키-또는-본문").doesNotContain("더-깊은-비밀");
		} finally {
			logger.detachAppender(appender);
		}
	}

	@Test
	void 원인_예외가_없으면_로그의_cause는_없음이다() {
		assertThat(FeedbackAnalysisService.causeChain(new AiFeedbackException("m", null, null))).isEqualTo("없음");
	}

	@Test
	void 이미_처리된_답변은_다시_분석하지_않는다() {
		Answer completed = savedAnswer();
		setStatus(completed, FeedbackStatus.COMPLETED);
		Answer failed = savedAnswer();
		setStatus(failed, FeedbackStatus.FAILED);

		service.analyze(completed.getId(), 0);
		service.analyze(failed.getId(), 0);

		verify(aiFeedbackService, never()).analyze(any(), any(), any());
		assertThat(statusOf(completed)).isEqualTo(FeedbackStatus.COMPLETED);
		assertThat(statusOf(failed)).isEqualTo(FeedbackStatus.FAILED);
	}

	private void setStatus(Answer answer, FeedbackStatus status) {
		jdbcTemplate.update("update answers set feedback_status = ?::feedback_status where id = ?", status.name(), answer.getId());
	}

	@Test
	void 분석하는_동안_다른_작업이_결과를_남겼다면_내_결과로_덮어쓰지_않고_사용량만_기록한다() {
		Answer answer = savedAnswer();
		// AI 호출 도중에 다른 작업이 이 답변을 FAILED로 확정한 상황(예: 재시도 경로와 겹침)
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenAnswer(invocation -> {
			setStatus(answer, FeedbackStatus.FAILED);
			return new FeedbackResult(List.of(new FeedbackItem(Judgment.CORRECT, "문장", "정확합니다.")),
				new TokenUsage(1000, 500));
		});

		service.analyze(answer.getId(), 0);

		// 상태는 다른 작업의 결과(FAILED)를 유지하고, 내 항목은 저장하지 않는다
		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.FAILED);
		assertThat(items(answer)).isEmpty();
		// 그래도 AI를 호출해 토큰은 썼으므로 사용량은 남긴다
		assertThat(usageLogs(answer)).hasSize(1);
	}

	// 복구 → 재시도가 일어난 것과 같은 DB 상태: 분석 요청 시도 번호가 1 올라가고 PENDING이 된다
	private void supersedeWithRetry(Answer answer) {
		jdbcTemplate.update("update answers set feedback_status = 'PENDING'::feedback_status, "
			+ "feedback_retry_count = feedback_retry_count + 1, feedback_attempt = feedback_attempt + 1 where id = ?",
			answer.getId());
	}

	private int retryCountOf(Answer answer) {
		return jdbcTemplate.queryForObject("select feedback_retry_count from answers where id = ?", Integer.class, answer.getId());
	}

	@Test
	void 분석하는_동안_복구와_재시도로_새_시도가_시작됐다면_성공_결과로_덮어쓰지_않고_사용량만_기록한다() {
		Answer answer = savedAnswer();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenAnswer(invocation -> {
			supersedeWithRetry(answer);
			return new FeedbackResult(List.of(new FeedbackItem(Judgment.CORRECT, "문장", "이전 시도의 결과")),
				new TokenUsage(1000, 500));
		});

		service.analyze(answer.getId(), 0);

		// 새 시도(PENDING, 시도 1)의 상태를 그대로 두고 이전 시도의 항목은 저장하지 않는다
		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.PENDING);
		assertThat(retryCountOf(answer)).isEqualTo(1);
		assertThat(items(answer)).isEmpty();
		// 그래도 AI를 호출해 토큰은 썼으므로 사용량은 남긴다
		assertThat(usageLogs(answer)).hasSize(1);
	}

	@Test
	void 분석하는_동안_새_시도가_시작됐다면_실패_기록으로_FAILED로_바꾸지_않는다() {
		Answer answer = savedAnswer();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenAnswer(invocation -> {
			supersedeWithRetry(answer);
			throw new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException(), null);
		});

		service.analyze(answer.getId(), 0);

		// 새 시도가 돌고 있는데 이전 시도의 실패가 FAILED로 바꾸면 안 된다
		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.PENDING);
		assertThat(retryCountOf(answer)).isEqualTo(1);
	}

	@Test
	void 시작할_때_이미_새_시도로_밀려난_요청은_AI를_호출하지_않는다() {
		Answer answer = savedAnswer();
		supersedeWithRetry(answer);

		service.analyze(answer.getId(), 0);

		verify(aiFeedbackService, never()).analyze(any(), any(), any());
		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.PENDING);
		assertThat(items(answer)).isEmpty();
	}

	@Test
	void 현재_시도_번호의_요청은_정상적으로_분석해_완료한다() {
		Answer answer = savedAnswer();
		supersedeWithRetry(answer);
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString()))
			.thenReturn(new FeedbackResult(List.of(new FeedbackItem(Judgment.CORRECT, "문장", "새 시도의 결과")), null));

		service.analyze(answer.getId(), 1);

		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.COMPLETED);
		assertThat(items(answer)).hasSize(1);
		assertThat(items(answer).get(0)).containsEntry("reason", "새 시도의 결과");
	}

	@Test
	void 실패_기록도_이미_다른_작업이_완료했다면_덮어쓰지_않는다() {
		Answer answer = savedAnswer();
		when(aiFeedbackService.analyze(anyString(), anyMap(), anyString())).thenAnswer(invocation -> {
			setStatus(answer, FeedbackStatus.COMPLETED);
			throw new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException(), null);
		});

		service.analyze(answer.getId(), 0);

		assertThat(statusOf(answer)).isEqualTo(FeedbackStatus.COMPLETED);
	}

	@Test
	void 없는_답변이면_AI를_호출하지_않고_조용히_끝낸다() {
		service.analyze("01HNOTEXISTANSWERID00000", 0);

		verify(aiFeedbackService, never()).analyze(any(), any(), any());
	}
}
