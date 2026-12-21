package com.example.iknewit.answer;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.config.AppProperties;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
// (롤백되므로 커밋 후 실행되는 AI 분석 리스너는 동작하지 않고, 발행된 분석 시작 이벤트는 RecordApplicationEvents로 확인한다)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@RecordApplicationEvents
class AnswerEditApiTest {

	private static final String ORIGINAL = "프로세스는 독립된 메모리 공간을 가진다";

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
	ChatMessageRepository chatMessageRepository;
	@Autowired
	ChatService chatService;
	@Autowired
	AppProperties appProperties;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;
	@Autowired
	ApplicationEvents events;

	private final String tag = "AE-" + UUID.randomUUID().toString().substring(0, 8);
	private int dayOffset = 0;

	// ---------- 준비 ----------

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("ae-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("수정")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	// 사용자당 하루 1건이라, 같은 사용자의 답변을 여러 개 만들 때는 날짜를 하루씩 달리한다
	private Answer saveAnswer(User user) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("프로세스와 스레드의 차이는?").evaluationCriteria(Map.of()).build());
		return answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content(ORIGINAL)
			.answeredDate(LocalDate.now().minusDays(dayOffset++)).build());
	}

	// 피드백 상태·재시도 횟수·분석 요청 시각을 DB에 직접 맞추고, 서비스가 최신 값을 읽도록 영속성 컨텍스트를 비운다
	private void setState(Answer answer, FeedbackStatus status, int retryCount) {
		entityManager.flush();
		jdbcTemplate.update("update answers set feedback_status = ?::feedback_status, feedback_retry_count = ?, "
			+ "feedback_viewed_at = now(), feedback_requested_at = now() - interval '1 hour' where id = ?",
			status.name(), retryCount, answer.getId());
		entityManager.clear();
	}

	private void setLearningCompleted(Answer answer) {
		entityManager.flush();
		jdbcTemplate.update("update answers set status = 'COMPLETED'::answer_status where id = ?", answer.getId());
		entityManager.clear();
	}

	private void saveItems(Answer answer) {
		Answer ref = answerRepository.getReferenceById(answer.getId());
		itemRepository.save(AnswerFeedbackItem.builder().answer(ref).judgment(Judgment.CORRECT)
			.targetText("독립된 메모리 공간").reason("정확합니다.").build());
		itemRepository.save(AnswerFeedbackItem.builder().answer(ref).judgment(Judgment.WRONG)
			.targetText("스레드는 느리다").reason("스레드가 더 가볍습니다.").build());
		itemRepository.flush();
	}

	private void saveChat(Answer answer) {
		Answer ref = answerRepository.getReferenceById(answer.getId());
		chatMessageRepository.save(ChatMessage.builder().answer(ref).role(ChatRole.ASSISTANT).content("첫 꼬리 질문").build());
		chatMessageRepository.save(ChatMessage.builder().answer(ref).role(ChatRole.USER).content("내 답").build());
		chatMessageRepository.save(ChatMessage.builder().answer(ref).role(ChatRole.ASSISTANT).content("다음 질문").build());
		chatMessageRepository.flush();
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions edit(User user, String answerId, String body) throws Exception {
		var request = put("/answers/" + answerId).header(HttpHeaders.AUTHORIZATION, bearer(user));
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mockMvc.perform(request);
	}

	private ResultActions editTo(User user, String answerId, String content) throws Exception {
		return edit(user, answerId, "{\"content\":\"" + content + "\"}");
	}

	private Map<String, Object> row(Answer answer) {
		return jdbcTemplate.queryForMap("select content, feedback_status::text as feedback_status, feedback_attempt, "
			+ "feedback_retry_count, feedback_viewed_at, feedback_requested_at from answers where id = ?", answer.getId());
	}

	private int count(String table, Answer answer) {
		return jdbcTemplate.queryForObject("select count(*) from " + table + " where answer_id = ?", Integer.class, answer.getId());
	}

	// ---------- 수정 ----------

	@Test
	void 완료된_피드백의_답변을_고치면_내용이_바뀌고_피드백과_대화가_지워지고_분석이_다시_시작된다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveItems(answer);
		saveChat(answer);
		setState(answer, FeedbackStatus.COMPLETED, 2);

		editTo(user, answer.getId(), "  프로세스는 메모리를 공유하지 않고 스레드는 공유한다  ")
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.answerId").value(answer.getId()))
			.andExpect(jsonPath("$.feedbackStatus").value("PENDING"))
			// 새 내용(앞뒤 공백은 제출과 같이 잘라서 저장)이 응답에 담긴다
			.andExpect(jsonPath("$.content").value("프로세스는 메모리를 공유하지 않고 스레드는 공유한다"))
			// 재시도 횟수는 수정으로 줄지도 초기화되지도 않는다(3 - 2 = 1)
			.andExpect(jsonPath("$.remainingRetries").value(1))
			.andExpect(jsonPath("$.learningCompleted").value(false))
			.andExpect(jsonPath("$.items.length()").value(0));

		Map<String, Object> row = row(answer);
		assertThat(row.get("content")).isEqualTo("프로세스는 메모리를 공유하지 않고 스레드는 공유한다");
		assertThat(row.get("feedback_status")).isEqualTo("PENDING");
		assertThat(row.get("feedback_attempt")).isEqualTo(1);
		assertThat(row.get("feedback_retry_count")).isEqualTo(2);
		// 피드백 확인 시각은 비워지고(새 피드백을 처음 보는 것으로), 분석 요청 시각은 지금으로 갱신된다
		assertThat(row.get("feedback_viewed_at")).isNull();
		assertThat(((Timestamp) row.get("feedback_requested_at")).toInstant()).isAfter(Instant.now().minus(1, ChronoUnit.MINUTES));
		// 옛 답변에 대한 피드백 항목과 꼬리 질문 대화는 모두 지워진다
		assertThat(count("answer_feedback_items", answer)).isZero();
		assertThat(count("chat_messages", answer)).isZero();
		// 커밋 후 새 시도 번호로 분석이 시작된다
		assertThat(events.stream(AnswerSubmitted.class).toList())
			.containsExactly(new AnswerSubmitted(answer.getId(), 1));
	}

	@Test
	void 분석이_실패했거나_진행_중인_답변도_고칠_수_있다() throws Exception {
		User user = saveUser();
		for (FeedbackStatus state : List.of(FeedbackStatus.FAILED, FeedbackStatus.PENDING)) {
			Answer answer = saveAnswer(user);
			setState(answer, state, 0);

			editTo(user, answer.getId(), "새로 쓴 답변입니다 열 글자 이상")
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.feedbackStatus").value("PENDING"));

			assertThat(row(answer).get("content")).isEqualTo("새로 쓴 답변입니다 열 글자 이상");
			assertThat(row(answer).get("feedback_attempt")).as("상태 %s", state).isEqualTo(1);
		}
	}

	@Test
	void 수정_횟수에는_상한이_없고_매번_시도_번호가_올라간다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);

		for (int i = 1; i <= 6; i++) {
			editTo(user, answer.getId(), "고친 답변 " + i + "번째입니다")
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.remainingRetries").value(3));
			assertThat(row(answer).get("feedback_attempt")).isEqualTo(i);
		}
		assertThat(row(answer).get("feedback_retry_count")).isEqualTo(0);
		assertThat(events.stream(AnswerSubmitted.class).map(AnswerSubmitted::attempt).toList())
			.containsExactly(1, 2, 3, 4, 5, 6);
	}

	@Test
	void 수정해도_재시도_한도_3회는_그대로_세어진다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		// 재시도를 이미 1회 썼고 지금은 실패한 상태
		setState(answer, FeedbackStatus.FAILED, 1);

		editTo(user, answer.getId(), "고쳐서 다시 보내는 답변입니다").andExpect(status().isAccepted());
		// 수정으로 PENDING이 된 분석이 다시 실패했다고 보고, 재시도는 남은 2회를 쓸 수 있다
		jdbcTemplate.update("update answers set feedback_status = 'FAILED'::feedback_status where id = ?", answer.getId());
		entityManager.clear();

		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.post("/answers/" + answer.getId() + "/feedback/retry").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.remainingRetries").value(1));
		Map<String, Object> row = row(answer);
		assertThat(row.get("feedback_retry_count")).isEqualTo(2);
		// 시도 번호는 수정(+1)과 재시도(+1)가 모두 반영된다
		assertThat(row.get("feedback_attempt")).isEqualTo(2);
	}

	@Test
	void 수정하면_이전_시도_번호의_분석_결과는_기록할_수_없고_새_번호만_기록할_수_있다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		editTo(user, answer.getId(), "고친 답변입니다 열 글자 이상").andExpect(status().isAccepted());

		// 옛 내용으로 돌던 분석(시도 0)은 새 답변에 결과를 붙이지 못한다
		assertThat(answerRepository.transitionFeedbackStatus(answer.getId(), 0, FeedbackStatus.PENDING, FeedbackStatus.COMPLETED))
			.isZero();
		assertThat(row(answer).get("feedback_status")).isEqualTo("PENDING");
		// 새 분석(시도 1)은 기록할 수 있다
		assertThat(answerRepository.transitionFeedbackStatus(answer.getId(), 1, FeedbackStatus.PENDING, FeedbackStatus.COMPLETED))
			.isEqualTo(1);
	}

	// ---------- 학습 완료 후 ----------

	@Test
	void 학습을_완료한_답변은_수정할_수_없고_아무것도_바뀌지_않는다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveItems(answer);
		setState(answer, FeedbackStatus.COMPLETED, 0);
		setLearningCompleted(answer);

		editTo(user, answer.getId(), "완료 뒤에 고치려는 답변입니다")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ANSWER_ALREADY_COMPLETED"));

		Map<String, Object> row = row(answer);
		assertThat(row.get("content")).isEqualTo(ORIGINAL);
		assertThat(row.get("feedback_status")).isEqualTo("COMPLETED");
		assertThat(row.get("feedback_attempt")).isEqualTo(0);
		assertThat(count("answer_feedback_items", answer)).isEqualTo(2);
		assertThat(events.stream(AnswerSubmitted.class).count()).isZero();
	}

	// ---------- 검증 ----------

	@Test
	void 공백을_뺀_10자_미만은_400_ANSWER_TOO_SHORT이고_10자부터_허용한다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);

		// 앞뒤 공백을 빼면 9자
		editTo(user, answer.getId(), "   " + "가".repeat(9) + "   ")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("ANSWER_TOO_SHORT"));
		editTo(user, answer.getId(), "          ")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("ANSWER_TOO_SHORT"));
		assertThat(row(answer).get("content")).isEqualTo(ORIGINAL);

		editTo(user, answer.getId(), " " + "가".repeat(10) + " ").andExpect(status().isAccepted());
		assertThat(row(answer).get("content")).isEqualTo("가".repeat(10));
	}

	@Test
	void 답변은_500자까지_허용하고_501자부터_400_VALIDATION_ERROR다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);

		editTo(user, answer.getId(), "가".repeat(501))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		assertThat(row(answer).get("content")).isEqualTo(ORIGINAL);

		editTo(user, answer.getId(), "가".repeat(500)).andExpect(status().isAccepted());
	}

	@Test
	void 본문이_없거나_content가_null이면_400이다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);

		edit(user, answer.getId(), null).andExpect(status().isBadRequest());
		edit(user, answer.getId(), "{}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		edit(user, answer.getId(), "{\"content\":null}").andExpect(status().isBadRequest());
		assertThat(row(answer).get("content")).isEqualTo(ORIGINAL);
	}

	// ---------- 권한 ----------

	@Test
	void 남의_답변과_없는_답변과_삭제된_답변은_같은_403이고_바뀌지_않는다() throws Exception {
		User owner = saveUser();
		User other = saveUser();
		Answer answer = saveAnswer(owner);
		Answer deleted = saveAnswer(owner);
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", deleted.getId());

		editTo(other, answer.getId(), "남이 고치려는 답변입니다").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		editTo(owner, "01HNOTEXISTANSWERID00000", "없는 답변을 고칩니다").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		editTo(owner, deleted.getId(), "삭제된 답변을 고칩니다").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

		assertThat(row(answer).get("content")).isEqualTo(ORIGINAL);
		assertThat(row(answer).get("feedback_attempt")).isEqualTo(0);
		assertThat(events.stream(AnswerSubmitted.class).count()).isZero();
	}

	@Test
	void 탈퇴한_계정의_토큰은_401이고_토큰이_없으면_401이다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		String token = bearer(user);
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());

		mockMvc.perform(put("/answers/" + answer.getId()).header(HttpHeaders.AUTHORIZATION, token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"탈퇴한 계정이 고칩니다 열 글자\"}"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		mockMvc.perform(put("/answers/" + answer.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"content\":\"토큰 없이 고칩니다 열 글자\"}"))
			.andExpect(status().isUnauthorized());
		assertThat(row(answer).get("content")).isEqualTo(ORIGINAL);
	}

	// ---------- 꼬리 질문과의 경합 ----------

	@Test
	void 대화를_준비한_뒤_답변이_수정되면_그_대화의_저장은_CHAT_CONFLICT다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		setState(answer, FeedbackStatus.COMPLETED, 0);
		// 대화가 비어 있는 상태에서 첫 메시지를 준비한다(마지막 메시지 id만으로는 수정을 알 수 없는 경우)
		ChatService.PreparedTurn turn = chatService.prepare(user.getId(), answer.getId(), "수정 전에 보낸 질문입니다");

		editTo(user, answer.getId(), "그 사이에 고친 답변입니다").andExpect(status().isAccepted());

		// 옛 답변을 보고 만든 AI 응답은 새 답변의 대화에 저장되지 않는다
		assertThatThrownBy(() -> chatService.commit(user.getId(), turn,
			new ChatReply("옛 답변 기준의 질문", new TokenUsage(800, 120)), () -> true))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CHAT_CONFLICT));
		assertThat(count("chat_messages", answer)).isZero();
	}

	// ---------- CORS ----------

	@Test
	void 허용_origin의_PUT_사전_요청을_허용한다() throws Exception {
		mockMvc.perform(options("/answers/01HXXX").header(HttpHeaders.ORIGIN, appProperties.frontendOrigins().get(0))
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type"))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, org.hamcrest.Matchers.containsString("PUT")));
	}
}
