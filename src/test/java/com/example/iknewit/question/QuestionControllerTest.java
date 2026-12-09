package com.example.iknewit.question;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.answer.FeedbackStatus;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserLevel;
import com.example.iknewit.user.UserLevelRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다.
// 질문 풀(시드 데이터)과 섞이지 않도록 테스트마다 고유한 분야 태그로 질문과 사용자 분야를 직접 만든다
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class QuestionControllerTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserLevelRepository userLevelRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	DailyQuestionAssignmentRepository assignmentRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	JwtProvider jwtProvider;

	private final String tag = "T-" + UUID.randomUUID().toString().substring(0, 8);

	private User saveUser(boolean onboarded, String timezone) {
		User user = User.builder()
			.email("q-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("질문"))
			.provider(AuthProvider.EMAIL)
			.timezone(timezone)
			.build();
		if (onboarded) {
			user.completeOnboarding(null);
		}
		return userRepository.saveAndFlush(user);
	}

	private User onboardedUser(LevelType level) {
		User user = saveUser(true, "Asia/Seoul");
		userLevelRepository.saveAndFlush(UserLevel.builder().userId(user.getId()).conceptTag(tag).level(level).build());
		return user;
	}

	private Question saveQuestion(LevelType difficulty) {
		return questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag)
			.difficulty(difficulty)
			.source(QuestionSource.PRESET)
			.content("테스트 질문 " + UUID.randomUUID())
			.evaluationCriteria(Map.of("mustInclude", List.of("정답 키워드"), "shouldInclude", List.of(), "commonMistakes", List.of()))
			.build());
	}

	private void assign(User user, Question question, LocalDate date) {
		assignmentRepository.saveAndFlush(DailyQuestionAssignment.builder()
			.userId(user.getId()).questionId(question.getId()).assignedDate(date).build());
	}

	private MvcResult today(User user) throws Exception {
		return mockMvc.perform(get("/questions/today")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtProvider.createAccessToken(user.getId()))).andReturn();
	}

	private String questionIdOf(MvcResult result) throws Exception {
		assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(200);
		return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
	}

	@Test
	void 탈퇴한_계정의_토큰은_유효해도_오늘의_질문이_401이고_배정도_만들지_않는다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		String token = "Bearer " + jwtProvider.createAccessToken(user.getId());
		user.softDelete();
		userRepository.saveAndFlush(user);

		// Access Token은 DB를 확인하지 않으므로, 서비스가 탈퇴 여부를 보고 TOKEN_INVALID로 거절해야 한다
		mockMvc.perform(get("/questions/today").header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));

		assertThat(assignmentRepository.findAll()).noneMatch(a -> a.getUserId().equals(user.getId()));
	}

	@Test
	void 온보딩을_하지_않았으면_403이다() throws Exception {
		User user = saveUser(false, "Asia/Seoul");

		MvcResult result = today(user);

		assertThat(result.getResponse().getStatus()).isEqualTo(403);
		assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.error.code"))
			.isEqualTo("ONBOARDING_REQUIRED");
	}

	@Test
	void 같은_날_두_번_호출해도_같은_질문이다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		for (int i = 0; i < 10; i++) {
			saveQuestion(LevelType.BEGINNER);
		}

		String first = questionIdOf(today(user));
		String second = questionIdOf(today(user));
		String third = questionIdOf(today(user));

		assertThat(second).isEqualTo(first);
		assertThat(third).isEqualTo(first);
		assertThat(assignmentRepository.findByUserIdAndAssignedDate(user.getId(),
			LocalDate.now(ZoneId.of("Asia/Seoul")))).isPresent();
	}

	@Test
	void 응답에_질문_정보가_담기고_채점_기준은_노출하지_않는다() throws Exception {
		User user = onboardedUser(LevelType.ELEMENTARY);
		Question question = saveQuestion(LevelType.ELEMENTARY);

		MvcResult result = today(user);

		mockMvc.perform(get("/questions/today")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtProvider.createAccessToken(user.getId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(question.getId()))
			.andExpect(jsonPath("$.content").value(question.getContent()))
			.andExpect(jsonPath("$.conceptTag").value(tag))
			.andExpect(jsonPath("$.difficulty").value("ELEMENTARY"))
			.andExpect(jsonPath("$.assignedDate").value(LocalDate.now(ZoneId.of("Asia/Seoul")).toString()));
		String body = result.getResponse().getContentAsString();
		assertThat(body).doesNotContain("evaluationCriteria", "mustInclude", "정답 키워드", "createdAt");
	}

	private Answer saveAnswer(User user, Question question, LocalDate date) {
		return answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(date).build());
	}

	private org.springframework.test.web.servlet.ResultActions todayJson(User user) throws Exception {
		return mockMvc.perform(get("/questions/today")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtProvider.createAccessToken(user.getId())));
	}

	@Test
	void 오늘_답변하기_전에는_answered가_false이고_답변_정보는_비어_있다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		saveQuestion(LevelType.BEGINNER);

		todayJson(user)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.answered").value(false))
			.andExpect(jsonPath("$.answerId").isEmpty())
			.andExpect(jsonPath("$.feedbackStatus").isEmpty());
	}

	@Test
	void 오늘_답변하면_answered_answerId_feedbackStatus가_채워진다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		Question question = saveQuestion(LevelType.BEGINNER);
		String today = LocalDate.now(ZoneId.of("Asia/Seoul")).toString();
		assign(user, question, LocalDate.parse(today));
		Answer answer = saveAnswer(user, question, LocalDate.parse(today));

		todayJson(user)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(question.getId()))
			.andExpect(jsonPath("$.answered").value(true))
			.andExpect(jsonPath("$.answerId").value(answer.getId()))
			.andExpect(jsonPath("$.feedbackStatus").value("PENDING"));
	}

	@Test
	void 학습을_완료했는지가_learningCompleted로_내려간다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		Question question = saveQuestion(LevelType.BEGINNER);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		assign(user, question, today);

		// 답변 전, 답변 후(학습은 아직)는 false
		todayJson(user).andExpect(jsonPath("$.learningCompleted").value(false));
		Answer answer = saveAnswer(user, question, today);
		todayJson(user)
			.andExpect(jsonPath("$.answered").value(true))
			.andExpect(jsonPath("$.learningCompleted").value(false));

		// 학습을 완료하면 true (새로고침해도 홈 카드가 "완료"로 보인다)
		answerRepository.transitionLearningStatus(answer.getId(),
			com.example.iknewit.answer.AnswerStatus.SUBMITTED, com.example.iknewit.answer.AnswerStatus.COMPLETED);
		todayJson(user)
			.andExpect(jsonPath("$.answered").value(true))
			.andExpect(jsonPath("$.learningCompleted").value(true));
	}

	@Test
	void feedbackStatus는_피드백_상태_변화를_그대로_반영한다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		Question question = saveQuestion(LevelType.BEGINNER);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		assign(user, question, today);
		Answer answer = saveAnswer(user, question, today);

		answerRepository.transitionFeedbackStatus(answer.getId(), 0, FeedbackStatus.PENDING, FeedbackStatus.COMPLETED);
		todayJson(user).andExpect(jsonPath("$.feedbackStatus").value("COMPLETED"));

		answerRepository.transitionFeedbackStatus(answer.getId(), 0, FeedbackStatus.COMPLETED, FeedbackStatus.FAILED);
		todayJson(user).andExpect(jsonPath("$.feedbackStatus").value("FAILED"));
	}

	@Test
	void 어제_답변이나_삭제된_답변이나_다른_사용자의_답변은_오늘_답변으로_세지_않는다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		User other = onboardedUser(LevelType.BEGINNER);
		Question question = saveQuestion(LevelType.BEGINNER);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		assign(user, question, today);
		// 어제 답변, 남의 오늘 답변
		saveAnswer(user, question, today.minusDays(1));
		saveAnswer(other, question, today);

		todayJson(user).andExpect(jsonPath("$.answered").value(false)).andExpect(jsonPath("$.answerId").isEmpty());

		// 오늘 답변이 있어도 삭제되면 답변하지 않은 것이다(다시 제출할 수 있다)
		Answer mine = saveAnswer(user, question, today);
		todayJson(user).andExpect(jsonPath("$.answered").value(true));
		mine.softDelete();
		answerRepository.saveAndFlush(mine);
		todayJson(user).andExpect(jsonPath("$.answered").value(false)).andExpect(jsonPath("$.answerId").isEmpty());
	}

	@Test
	void 최근_30일_안에_나온_질문은_제외한다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		Question recent = saveQuestion(LevelType.BEGINNER);
		Question boundary = saveQuestion(LevelType.BEGINNER);
		Question old = saveQuestion(LevelType.BEGINNER);
		assign(user, recent, today.minusDays(1));
		assign(user, boundary, today.minusDays(30)); // 30일 전은 아직 "최근"에 포함
		assign(user, old, today.minusDays(31)); // 31일 전부터는 다시 출제할 수 있다

		// 후보는 31일 전에 나온 질문 하나뿐이라 항상 그 질문이다
		assertThat(questionIdOf(today(user))).isEqualTo(old.getId());
	}

	@Test
	void 후보가_여럿이면_후보_안에서만_고른다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		Question excluded = saveQuestion(LevelType.BEGINNER);
		assign(user, excluded, today.minusDays(3));
		List<Question> candidates = List.of(saveQuestion(LevelType.BEGINNER), saveQuestion(LevelType.BEGINNER),
			saveQuestion(LevelType.BEGINNER));

		String picked = questionIdOf(today(user));

		assertThat(picked).isIn(candidates.stream().map(Question::getId).toList());
	}

	@Test
	void 질문이_소진되면_가장_오래전에_나온_질문을_다시_낸다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		Question fiveDaysAgo = saveQuestion(LevelType.BEGINNER);
		Question tenDaysAgo = saveQuestion(LevelType.BEGINNER);
		Question twoDaysAgo = saveQuestion(LevelType.BEGINNER);
		assign(user, fiveDaysAgo, today.minusDays(5));
		assign(user, tenDaysAgo, today.minusDays(10));
		assign(user, twoDaysAgo, today.minusDays(2));

		assertThat(questionIdOf(today(user))).isEqualTo(tenDaysAgo.getId());
	}

	@Test
	void 같은_질문이_여러_번_나온_경우에도_가장_최근_출제일로_오래된_질문을_고른다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		Question a = saveQuestion(LevelType.BEGINNER);
		Question b = saveQuestion(LevelType.BEGINNER);
		// a는 40일 전과 3일 전에 나왔고, b는 20일 전에 한 번 나왔다. 가장 최근 출제일이 더 오래된 쪽은 b다
		assign(user, a, today.minusDays(40));
		assign(user, a, today.minusDays(3));
		assign(user, b, today.minusDays(20));

		assertThat(questionIdOf(today(user))).isEqualTo(b.getId());
	}

	@Test
	void 선택하지_않은_수준의_질문은_나오지_않는다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		saveQuestion(LevelType.INTERMEDIATE);
		Question matching = saveQuestion(LevelType.BEGINNER);

		assertThat(questionIdOf(today(user))).isEqualTo(matching.getId());
	}

	@Test
	void 사용자가_고른_분야와_수준에_맞는_질문이_없으면_503이다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		saveQuestion(LevelType.INTERMEDIATE); // 분야는 같지만 수준이 다르다

		MvcResult result = today(user);

		assertThat(result.getResponse().getStatus()).isEqualTo(503);
		assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.error.code"))
			.isEqualTo("NO_QUESTIONS_AVAILABLE");
	}

	@Test
	void 오늘_날짜는_사용자_타임존_기준이다() throws Exception {
		// UTC+14와 UTC-12는 26시간 차이라 같은 순간에도 항상 날짜가 다르다
		User ahead = saveUser(true, "Pacific/Kiritimati");
		User behind = saveUser(true, "Etc/GMT+12");
		for (User user : List.of(ahead, behind)) {
			userLevelRepository.saveAndFlush(UserLevel.builder()
				.userId(user.getId()).conceptTag(tag).level(LevelType.BEGINNER).build());
		}
		saveQuestion(LevelType.BEGINNER);

		MvcResult aheadResult = today(ahead);
		MvcResult behindResult = today(behind);

		String aheadDate = JsonPath.read(aheadResult.getResponse().getContentAsString(), "$.assignedDate");
		String behindDate = JsonPath.read(behindResult.getResponse().getContentAsString(), "$.assignedDate");
		assertThat(aheadDate).isEqualTo(LocalDate.now(ZoneId.of("Pacific/Kiritimati")).toString());
		assertThat(behindDate).isEqualTo(LocalDate.now(ZoneId.of("Etc/GMT+12")).toString());
		assertThat(aheadDate).isNotEqualTo(behindDate);
	}

	@Test
	void 여러_분야를_고르면_그중_하나에서_나온다() throws Exception {
		User user = onboardedUser(LevelType.BEGINNER);
		String otherTag = tag + "-b";
		userLevelRepository.saveAndFlush(UserLevel.builder()
			.userId(user.getId()).conceptTag(otherTag).level(LevelType.INTERMEDIATE).build());
		Question first = saveQuestion(LevelType.BEGINNER);
		Question second = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(otherTag).difficulty(LevelType.INTERMEDIATE).source(QuestionSource.PRESET)
			.content("다른 분야 질문").evaluationCriteria(Map.of()).build());
		// 같은 분야지만 사용자가 고른 수준이 아닌 질문과, 고르지 않은 분야의 질문은 제외된다
		saveQuestion(LevelType.INTERMEDIATE);
		questionRepository.saveAndFlush(Question.builder()
			.conceptTag(otherTag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("제외될 질문").evaluationCriteria(Map.of()).build());

		String picked = questionIdOf(today(user));

		assertThat(picked).isIn(first.getId(), second.getId());
	}

	@Test
	void 다른_사용자의_배정은_영향을_주지_않는다() throws Exception {
		User first = onboardedUser(LevelType.BEGINNER);
		User second = onboardedUser(LevelType.BEGINNER);
		Question only = saveQuestion(LevelType.BEGINNER);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		assign(first, only, today.minusDays(1));

		// first에게는 최근 질문이지만 second에게는 아니다
		assertThat(questionIdOf(today(second))).isEqualTo(only.getId());
	}

	@Test
	void 토큰이_없으면_401이다() throws Exception {
		mockMvc.perform(get("/questions/today"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
	}
}
