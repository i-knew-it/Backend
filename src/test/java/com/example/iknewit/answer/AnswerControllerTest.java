package com.example.iknewit.answer;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.question.DailyQuestionAssignment;
import com.example.iknewit.question.DailyQuestionAssignmentRepository;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
// (롤백되므로 커밋 후 실행되는 AI 분석 리스너는 이 테스트에서 동작하지 않는다)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AnswerControllerTest {

	private static final String VALID_CONTENT = "프로세스는 독립된 메모리 공간을 가진다";

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	DailyQuestionAssignmentRepository assignmentRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	JwtProvider jwtProvider;

	private final String tag = "A-" + UUID.randomUUID().toString().substring(0, 8);

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("a-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("답변"))
			.provider(AuthProvider.EMAIL)
			.timezone("Asia/Seoul")
			.build());
	}

	private LocalDate today() {
		return LocalDate.now(ZoneId.of("Asia/Seoul"));
	}

	private Question saveQuestion() {
		return questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag)
			.difficulty(LevelType.BEGINNER)
			.source(QuestionSource.PRESET)
			.content("테스트 질문 " + UUID.randomUUID())
			.evaluationCriteria(Map.of("mustInclude", List.of("정답 키워드"), "shouldInclude", List.of(), "commonMistakes", List.of()))
			.build());
	}

	private void assign(User user, Question question, LocalDate date) {
		assignmentRepository.saveAndFlush(DailyQuestionAssignment.builder()
			.userId(user.getId()).questionId(question.getId()).assignedDate(date).build());
	}

	private ResultActions submit(User user, String questionId, String content) throws Exception {
		String body = "{\"questionId\":\"" + questionId + "\",\"content\":\"" + content + "\"}";
		return mockMvc.perform(post("/answers")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtProvider.createAccessToken(user.getId()))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private Long answerCount(User user) {
		return answerRepository.findAll().stream().filter(a -> a.getUserId().equals(user.getId())).count();
	}

	@Test
	void 오늘_배정된_질문에_답하면_202와_PENDING을_돌려주고_저장한다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion();
		assign(user, question, today());

		String json = submit(user, question.getId(), VALID_CONTENT)
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.feedbackStatus").value("PENDING"))
			.andReturn().getResponse().getContentAsString();

		String answerId = JsonPath.read(json, "$.answerId");
		Answer saved = answerRepository.findById(answerId).orElseThrow();
		assertThat(saved.getUserId()).isEqualTo(user.getId());
		assertThat(saved.getQuestionId()).isEqualTo(question.getId());
		assertThat(saved.getContent()).isEqualTo(VALID_CONTENT);
		assertThat(saved.getAnsweredDate()).isEqualTo(today());
		assertThat(saved.getStatus()).isEqualTo(AnswerStatus.SUBMITTED);
		assertThat(saved.getFeedbackStatus()).isEqualTo(FeedbackStatus.PENDING);
	}

	@Test
	void 앞뒤_공백은_잘라서_저장한다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion();
		assign(user, question, today());

		String json = submit(user, question.getId(), "   " + VALID_CONTENT + "   ")
			.andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();

		Answer saved = answerRepository.findById(JsonPath.<String>read(json, "$.answerId")).orElseThrow();
		assertThat(saved.getContent()).isEqualTo(VALID_CONTENT);
	}

	@Test
	void 공백을_뺀_길이가_10자_미만이면_400이고_저장하지_않는다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion();
		assign(user, question, today());

		// 9자
		submit(user, question.getId(), "123456789")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("ANSWER_TOO_SHORT"));
		// 공백을 붙여 길이만 채운 경우
		submit(user, question.getId(), "   123456789   ")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("ANSWER_TOO_SHORT"));
		// 공백만 입력
		submit(user, question.getId(), "          ")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("ANSWER_TOO_SHORT"));

		assertThat(answerCount(user)).isZero();
	}

	@Test
	void 정확히_10자는_허용한다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion();
		assign(user, question, today());

		submit(user, question.getId(), "1234567890").andExpect(status().isAccepted());
	}

	@Test
	void 정확히_500자는_허용한다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion();
		assign(user, question, today());

		submit(user, question.getId(), "가".repeat(500)).andExpect(status().isAccepted());
	}

	@Test
	void 최대_길이를_넘으면_400이고_저장하지_않는다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion();
		assign(user, question, today());

		submit(user, question.getId(), "가".repeat(501))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.error.message").value("답변은 500자 이하로 입력해주세요."));

		assertThat(answerCount(user)).isZero();
	}

	@Test
	void 본문_필드가_빠지면_VALIDATION_ERROR다() throws Exception {
		User user = saveUser();
		String token = "Bearer " + jwtProvider.createAccessToken(user.getId());

		mockMvc.perform(post("/answers").header(HttpHeaders.AUTHORIZATION, token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"questionId\":\"01HXXX\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		mockMvc.perform(post("/answers").header(HttpHeaders.AUTHORIZATION, token)
				.contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"" + VALID_CONTENT + "\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
	}

	@Test
	void 오늘_이미_답변했으면_409다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion();
		assign(user, question, today());
		submit(user, question.getId(), VALID_CONTENT).andExpect(status().isAccepted());

		submit(user, question.getId(), VALID_CONTENT + " 다시")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ALREADY_ANSWERED_TODAY"));

		assertThat(answerCount(user)).isEqualTo(1);
	}

	@Test
	void 삭제된_답변은_오늘_답변으로_치지_않는다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion();
		assign(user, question, today());
		String json = submit(user, question.getId(), VALID_CONTENT)
			.andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
		Answer first = answerRepository.findById(JsonPath.<String>read(json, "$.answerId")).orElseThrow();
		first.softDelete();
		answerRepository.saveAndFlush(first);

		submit(user, question.getId(), VALID_CONTENT + " 다시").andExpect(status().isAccepted());
	}

	@Test
	void 오늘_배정되지_않은_질문이면_403이다() throws Exception {
		User user = saveUser();
		Question assigned = saveQuestion();
		Question other = saveQuestion();
		assign(user, assigned, today());

		submit(user, other.getId(), VALID_CONTENT)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

		assertThat(answerCount(user)).isZero();
	}

	@Test
	void 어제_배정된_질문이나_존재하지_않는_질문도_403이다() throws Exception {
		User user = saveUser();
		Question yesterday = saveQuestion();
		assign(user, yesterday, today().minusDays(1));

		submit(user, yesterday.getId(), VALID_CONTENT).andExpect(status().isForbidden());
		submit(user, "01HNOTEXISTQUESTIONID0000", VALID_CONTENT).andExpect(status().isForbidden());
	}

	@Test
	void 다른_사용자에게_배정된_질문에는_답할_수_없다() throws Exception {
		User me = saveUser();
		User someone = saveUser();
		Question question = saveQuestion();
		assign(someone, question, today());

		submit(me, question.getId(), VALID_CONTENT)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
	}

	@Test
	void 답변이_너무_짧으면_중복_여부보다_먼저_400이다() throws Exception {
		User user = saveUser();
		Question question = saveQuestion();
		assign(user, question, today());
		submit(user, question.getId(), VALID_CONTENT).andExpect(status().isAccepted());

		submit(user, question.getId(), "짧음")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("ANSWER_TOO_SHORT"));
	}

	@Test
	void 토큰이_없으면_401이다() throws Exception {
		mockMvc.perform(post("/answers").contentType(MediaType.APPLICATION_JSON)
				.content("{\"questionId\":\"01HXXX\",\"content\":\"" + VALID_CONTENT + "\"}"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
	}
}
