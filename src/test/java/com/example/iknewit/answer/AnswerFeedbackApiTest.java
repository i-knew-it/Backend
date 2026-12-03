package com.example.iknewit.answer;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
// (롤백되므로 커밋 후 실행되는 AI 분석 리스너는 이 테스트에서 동작하지 않는다)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AnswerFeedbackApiTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	AnswerFeedbackItemRepository itemRepository;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;

	private final String tag = "FA-" + UUID.randomUUID().toString().substring(0, 8);

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("fa-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("피드백")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	private int dayOffset = 0;

	// 사용자당 하루 1건(부분 UNIQUE 인덱스)이라, 같은 사용자의 답변을 여러 개 만들 때는 날짜를 하루씩 달리한다
	private Answer saveAnswer(User user) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("테스트 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		return answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(LocalDate.now().minusDays(dayOffset++)).build());
	}

	// 상태·재시도 횟수를 DB에 직접 맞추고, 서비스가 최신 값을 읽도록 영속성 컨텍스트를 비운다
	private void setState(Answer answer, FeedbackStatus status, int retryCount) {
		entityManager.flush();
		jdbcTemplate.update("update answers set feedback_status = ?::feedback_status, feedback_retry_count = ? where id = ?",
			status.name(), retryCount, answer.getId());
		entityManager.clear();
	}

	private void saveItems(Answer answer) {
		Answer ref = answerRepository.getReferenceById(answer.getId());
		itemRepository.save(AnswerFeedbackItem.builder().answer(ref).judgment(Judgment.CORRECT)
			.targetText("독립된 메모리 공간").reason("정확합니다.").build());
		itemRepository.save(AnswerFeedbackItem.builder().answer(ref).judgment(Judgment.MISSING)
			.targetText(null).reason("컨텍스트 스위칭 설명이 없습니다.").build());
		itemRepository.save(AnswerFeedbackItem.builder().answer(ref).judgment(Judgment.WRONG)
			.targetText("스레드는 느리다").reason("스레드가 더 가볍습니다.").build());
		itemRepository.flush();
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions getFeedback(User user, String answerId) throws Exception {
		return mockMvc.perform(get("/answers/" + answerId + "/feedback").header(HttpHeaders.AUTHORIZATION, bearer(user)));
	}

	private ResultActions retry(User user, String answerId) throws Exception {
		return mockMvc.perform(post("/answers/" + answerId + "/feedback/retry").header(HttpHeaders.AUTHORIZATION, bearer(user)));
	}

	private Instant viewedAt(Answer answer) {
		Timestamp viewed = jdbcTemplate.queryForObject("select feedback_viewed_at from answers where id = ?",
			Timestamp.class, answer.getId());
		return viewed == null ? null : viewed.toInstant();
	}

	private int retryCount(Answer answer) {
		return jdbcTemplate.queryForObject("select feedback_retry_count from answers where id = ?", Integer.class, answer.getId());
	}

	// ---------- 조회 ----------

	@Test
	void 완료된_피드백은_항목을_저장_순서대로_돌려준다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveItems(answer);
		setState(answer, FeedbackStatus.COMPLETED, 0);

		getFeedback(user, answer.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.answerId").value(answer.getId()))
			.andExpect(jsonPath("$.feedbackStatus").value("COMPLETED"))
			.andExpect(jsonPath("$.remainingRetries").value(3))
			.andExpect(jsonPath("$.items.length()").value(3))
			.andExpect(jsonPath("$.content").value("프로세스는 독립된 메모리 공간을 가진다"))
			.andExpect(jsonPath("$.items[0].judgment").value("CORRECT"))
			.andExpect(jsonPath("$.items[0].targetText").value("독립된 메모리 공간"))
			.andExpect(jsonPath("$.items[0].reason").value("정확합니다."))
			.andExpect(jsonPath("$.items[1].judgment").value("MISSING"))
			.andExpect(jsonPath("$.items[1].targetText").doesNotExist())
			.andExpect(jsonPath("$.items[2].judgment").value("WRONG"));
	}

	@Test
	void 학습을_완료했는지가_learningCompleted로_내려간다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveItems(answer);
		setState(answer, FeedbackStatus.COMPLETED, 0);

		// 아직 학습을 완료하지 않았다(피드백이 COMPLETED여도 학습 완료와는 별개다)
		getFeedback(user, answer.getId())
			.andExpect(jsonPath("$.feedbackStatus").value("COMPLETED"))
			.andExpect(jsonPath("$.learningCompleted").value(false));

		// 학습을 완료한 뒤에는 새로고침해도 true다
		jdbcTemplate.update("update answers set status = 'COMPLETED'::answer_status where id = ?", answer.getId());
		entityManager.clear();
		getFeedback(user, answer.getId())
			.andExpect(jsonPath("$.feedbackStatus").value("COMPLETED"))
			.andExpect(jsonPath("$.learningCompleted").value(true));
	}

	@Test
	void 재시도_응답의_learningCompleted는_false다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		setState(answer, FeedbackStatus.FAILED, 0);

		retry(user, answer.getId())
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.learningCompleted").value(false));
	}

	@Test
	void 항목_id는_저장된_항목의_id이고_저장_순서대로_커진다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveItems(answer);
		setState(answer, FeedbackStatus.COMPLETED, 0);

		String body = getFeedback(user, answer.getId()).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();

		List<String> ids = JsonPath.read(body, "$.items[*].id");
		List<String> stored = itemRepository.findByAnswerIdOrderByIdAsc(answer.getId()).stream()
			.map(AnswerFeedbackItem::getId).toList();
		assertThat(ids).hasSize(3).containsExactlyElementsOf(stored).doesNotHaveDuplicates();
		assertThat(ids).allSatisfy(id -> assertThat(id).hasSize(26));
		// ULID는 시간순이라 응답 순서(AI가 돌려준 순서)와 id 정렬 순서가 같다
		assertThat(ids).isSorted();
	}

	@Test
	void 답변_원문은_피드백_상태와_상관없이_내려간다() throws Exception {
		User user = saveUser();
		Answer pending = saveAnswer(user);
		Answer failed = saveAnswer(user);
		setState(failed, FeedbackStatus.FAILED, 0);

		getFeedback(user, pending.getId())
			.andExpect(jsonPath("$.feedbackStatus").value("PENDING"))
			.andExpect(jsonPath("$.content").value("프로세스는 독립된 메모리 공간을 가진다"));
		getFeedback(user, failed.getId())
			.andExpect(jsonPath("$.feedbackStatus").value("FAILED"))
			.andExpect(jsonPath("$.content").value("프로세스는 독립된 메모리 공간을 가진다"));
		// 재시도 응답에도 같은 원문이 담긴다
		retry(user, failed.getId())
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.content").value("프로세스는 독립된 메모리 공간을 가진다"));
	}

	@Test
	void 처리_중이거나_실패한_피드백은_항목이_비어_있다() throws Exception {
		User user = saveUser();
		Answer pending = saveAnswer(user);
		getFeedback(user, pending.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.feedbackStatus").value("PENDING"))
			.andExpect(jsonPath("$.items.length()").value(0));

		Answer failed = saveAnswer(user);
		setState(failed, FeedbackStatus.FAILED, 1);
		getFeedback(user, failed.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.feedbackStatus").value("FAILED"))
			.andExpect(jsonPath("$.remainingRetries").value(2))
			.andExpect(jsonPath("$.items.length()").value(0));
	}

	// 실패 원인을 DB에 직접 맞춘다(영속성 컨텍스트도 비운다)
	private void setFailureReason(Answer answer, String reason) {
		entityManager.flush();
		jdbcTemplate.update("update answers set feedback_failure_reason = ?::feedback_failure_reason where id = ?", reason, answer.getId());
		entityManager.clear();
	}

	@Test
	void 실패한_피드백은_원인과_사용자용_메시지를_함께_내려준다() throws Exception {
		User user = saveUser();
		String[][] cases = {
			{"AI_UNAVAILABLE", "AI와 통신하지 못했습니다. 잠시 후 다시 시도해주세요."},
			{"AI_RESPONSE_INVALID", "AI가 올바른 피드백을 만들지 못했습니다. 다시 시도해주세요."},
			{"ANALYSIS_INTERRUPTED", "분석이 중간에 끊겼습니다. 다시 시도해주세요."},
			{"INTERNAL_ERROR", "분석 중 오류가 발생했습니다. 다시 시도해주세요."},
		};
		for (String[] c : cases) {
			Answer failed = saveAnswer(user);
			setState(failed, FeedbackStatus.FAILED, 0);
			setFailureReason(failed, c[0]);
			getFeedback(user, failed.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.feedbackStatus").value("FAILED"))
				.andExpect(jsonPath("$.errorCode").value(c[0]))
				.andExpect(jsonPath("$.errorMessage").value(c[1]));
		}
	}

	@Test
	void 원인이_기록되지_않은_FAILED는_일반_메시지를_내려준다() throws Exception {
		User user = saveUser();
		Answer failed = saveAnswer(user);
		setState(failed, FeedbackStatus.FAILED, 0);

		getFeedback(user, failed.getId())
			.andExpect(jsonPath("$.errorCode").doesNotExist())
			.andExpect(jsonPath("$.errorMessage").value("AI 분석에 실패했습니다. 다시 시도해주세요."));
	}

	@Test
	void 실패가_아니면_오류_정보는_없다() throws Exception {
		User user = saveUser();
		Answer pending = saveAnswer(user);
		getFeedback(user, pending.getId())
			.andExpect(jsonPath("$.feedbackStatus").value("PENDING"))
			.andExpect(jsonPath("$.errorCode").doesNotExist())
			.andExpect(jsonPath("$.errorMessage").doesNotExist());

		Answer completed = saveAnswer(user);
		saveItems(completed);
		setState(completed, FeedbackStatus.COMPLETED, 0);
		getFeedback(user, completed.getId())
			.andExpect(jsonPath("$.errorCode").doesNotExist())
			.andExpect(jsonPath("$.errorMessage").doesNotExist());
	}

	@Test
	void 재시도하면_실패_원인이_비워진다() throws Exception {
		User user = saveUser();
		Answer failed = saveAnswer(user);
		setState(failed, FeedbackStatus.FAILED, 0);
		setFailureReason(failed, "AI_UNAVAILABLE");

		retry(user, failed.getId())
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.feedbackStatus").value("PENDING"))
			.andExpect(jsonPath("$.errorCode").doesNotExist())
			.andExpect(jsonPath("$.errorMessage").doesNotExist());
		assertThat(jdbcTemplate.queryForObject("select feedback_failure_reason::text from answers where id = ?",
			String.class, failed.getId())).isNull();
	}

	@Test
	void 완료된_피드백을_처음_조회할_때만_확인_시각을_기록한다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveItems(answer);
		setState(answer, FeedbackStatus.COMPLETED, 0);
		assertThat(viewedAt(answer)).isNull();

		getFeedback(user, answer.getId()).andExpect(status().isOk());
		Instant first = viewedAt(answer);
		assertThat(first).isNotNull();

		Thread.sleep(20);
		getFeedback(user, answer.getId()).andExpect(status().isOk());

		// 두 번째 조회가 처음 시각을 덮어쓰지 않는다
		assertThat(viewedAt(answer)).isEqualTo(first);
	}

	@Test
	void 완료되지_않은_피드백을_조회해도_확인_시각은_기록하지_않는다() throws Exception {
		User user = saveUser();
		Answer pending = saveAnswer(user);
		Answer failed = saveAnswer(user);
		setState(failed, FeedbackStatus.FAILED, 0);

		getFeedback(user, pending.getId()).andExpect(status().isOk());
		getFeedback(user, failed.getId()).andExpect(status().isOk());

		assertThat(viewedAt(pending)).isNull();
		assertThat(viewedAt(failed)).isNull();
	}

	@Test
	void 조회가_학습_상태를_바꾸지_않는다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveItems(answer);
		setState(answer, FeedbackStatus.COMPLETED, 0);

		getFeedback(user, answer.getId()).andExpect(status().isOk());

		assertThat(jdbcTemplate.queryForObject("select status::text from answers where id = ?", String.class, answer.getId()))
			.isEqualTo("SUBMITTED");
	}

	@Test
	void 남의_답변과_없는_답변과_삭제된_답변은_같은_403이다() throws Exception {
		User owner = saveUser();
		User other = saveUser();
		Answer answer = saveAnswer(owner);
		Answer deleted = saveAnswer(owner);
		deleted.softDelete();
		answerRepository.saveAndFlush(deleted);

		getFeedback(other, answer.getId()).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		getFeedback(owner, "01HNOTEXISTANSWERID00000").andExpect(status().isForbidden());
		getFeedback(owner, deleted.getId()).andExpect(status().isForbidden());
	}

	@Test
	void 탈퇴한_계정의_토큰으로는_조회도_재시도도_401이다() throws Exception {
		User user = saveUser();
		Answer completed = saveAnswer(user);
		saveItems(completed);
		setState(completed, FeedbackStatus.COMPLETED, 0);
		Answer failed = saveAnswer(user);
		setState(failed, FeedbackStatus.FAILED, 0);
		// 토큰은 아직 유효하지만 계정이 그 사이 탈퇴(soft delete)한 상황
		User withdrawn = userRepository.findById(user.getId()).orElseThrow();
		withdrawn.softDelete();
		userRepository.saveAndFlush(withdrawn);
		String token = bearer(user);

		mockMvc.perform(get("/answers/" + completed.getId() + "/feedback").header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		mockMvc.perform(post("/answers/" + failed.getId() + "/feedback/retry").header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));

		// 거절되었으니 상태·횟수·확인 시각은 그대로다
		assertThat(retryCount(failed)).isZero();
		assertThat(jdbcTemplate.queryForObject("select feedback_status::text from answers where id = ?", String.class, failed.getId()))
			.isEqualTo("FAILED");
		assertThat(viewedAt(completed)).isNull();
	}

	@Test
	void 조회와_재시도는_토큰이_없으면_401이다() throws Exception {
		mockMvc.perform(get("/answers/01HXXX/feedback")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/answers/01HXXX/feedback/retry")).andExpect(status().isUnauthorized());
	}

	// ---------- 재시도 ----------

	@Test
	void 실패한_피드백은_재시도하면_PENDING이_되고_횟수가_올라간다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		setState(answer, FeedbackStatus.FAILED, 0);

		retry(user, answer.getId())
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.answerId").value(answer.getId()))
			.andExpect(jsonPath("$.feedbackStatus").value("PENDING"))
			.andExpect(jsonPath("$.remainingRetries").value(2))
			.andExpect(jsonPath("$.items.length()").value(0));

		assertThat(retryCount(answer)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("select feedback_status::text from answers where id = ?", String.class, answer.getId()))
			.isEqualTo("PENDING");
	}

	@Test
	void 남은_횟수는_재시도마다_줄어들어_마지막_재시도는_0이_된다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		setState(answer, FeedbackStatus.FAILED, 2);

		retry(user, answer.getId())
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.remainingRetries").value(0));
		assertThat(retryCount(answer)).isEqualTo(3);
	}

	@Test
	void 횟수를_모두_쓰면_FEEDBACK_RETRY_LIMIT_EXCEEDED다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		setState(answer, FeedbackStatus.FAILED, 3);

		retry(user, answer.getId())
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("FEEDBACK_RETRY_LIMIT_EXCEEDED"));

		// 거절되면 상태·횟수가 그대로다
		assertThat(retryCount(answer)).isEqualTo(3);
		assertThat(jdbcTemplate.queryForObject("select feedback_status::text from answers where id = ?", String.class, answer.getId()))
			.isEqualTo("FAILED");
		getFeedback(user, answer.getId()).andExpect(jsonPath("$.remainingRetries").value(0));
	}

	@Test
	void 실패가_아닌_상태는_FEEDBACK_NOT_RETRYABLE이다() throws Exception {
		User user = saveUser();
		Answer pending = saveAnswer(user);
		Answer completed = saveAnswer(user);
		setState(completed, FeedbackStatus.COMPLETED, 0);

		retry(user, pending.getId())
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("FEEDBACK_NOT_RETRYABLE"));
		retry(user, completed.getId())
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("FEEDBACK_NOT_RETRYABLE"));

		assertThat(retryCount(pending)).isZero();
		assertThat(retryCount(completed)).isZero();
	}

	@Test
	void 남의_답변이나_없는_답변은_재시도할_수_없다() throws Exception {
		User owner = saveUser();
		User other = saveUser();
		Answer answer = saveAnswer(owner);
		setState(answer, FeedbackStatus.FAILED, 0);

		retry(other, answer.getId()).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		retry(owner, "01HNOTEXISTANSWERID00000").andExpect(status().isForbidden());

		// 남이 눌러도 내 답변의 상태·횟수는 그대로다
		assertThat(retryCount(answer)).isZero();
		assertThat(jdbcTemplate.queryForObject("select feedback_status::text from answers where id = ?", String.class, answer.getId()))
			.isEqualTo("FAILED");
	}
}
