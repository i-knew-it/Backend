package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.notification.PushSender.PushMessage;
import com.example.iknewit.notification.PushSender.PushResult;
import com.example.iknewit.question.DailyQuestionAssignment;
import com.example.iknewit.question.DailyQuestionAssignmentRepository;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserLevel;
import com.example.iknewit.user.UserLevelRepository;
import com.example.iknewit.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다.
// 실제 FCM은 부르지 않고 PushSender를 가짜로 바꾼다. 알림 대상 조회는 DB 전체를 보므로(로컬 DB의 다른 사용자 포함)
// 시작할 때 같은 테스트 트랜잭션 안에서 기존 알림 설정을 모두 끈다(끝나면 롤백된다).
// NotificationApiTest와 같은 구성(가짜 빈, 같은 속성)이라 스프링 컨텍스트를 공유한다. 컨텍스트마다 연결 풀이 연결을 잡아 두므로
// 풀을 줄였다(전체 실행에서 로컬 DB의 최대 연결 수를 넘으면 다른 클래스의 기동이 실패한다)
@SpringBootTest(properties = {"spring.datasource.hikari.maximum-pool-size=5", "spring.datasource.hikari.minimum-idle=1"})
@AutoConfigureMockMvc
@Transactional
class NotificationSchedulerTest {

	// 서울 2030-01-15 09:00, 뉴욕(EST, UTC-5) 2030-01-14 19:00
	private static final Instant NOW = Instant.parse("2030-01-15T00:00:00Z");
	private static final LocalDate SEOUL_DATE = LocalDate.of(2030, 1, 15);
	private static final LocalDate NEW_YORK_DATE = LocalDate.of(2030, 1, 14);

	@Autowired
	NotificationScheduler scheduler;
	@Autowired
	NotificationDispatcher dispatcher;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserLevelRepository userLevelRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	DailyQuestionAssignmentRepository assignmentRepository;
	@Autowired
	UserNotificationSettingRepository settingRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	UserFcmTokenRepository tokenRepository;
	@Autowired
	NotificationLogRepository logRepository;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	com.example.iknewit.question.QuestionService questionService;
	@Autowired
	FcmService fcmService;
	@MockitoBean
	PushSender pushSender;

	private final String tag = "N-" + UUID.randomUUID().toString().substring(0, 8);

	@BeforeEach
	void setUp() {
		jdbcTemplate.update("update user_notification_settings set enabled = false");
		when(pushSender.isEnabled()).thenReturn(true);
		when(pushSender.send(any(), any())).thenAnswer(invocation -> {
			List<String> tokens = invocation.getArgument(0);
			return new PushResult(tokens.size(), 0, List.of());
		});
	}

	private record Fixture(User user, List<String> tokens) {
		String userId() {
			return user.getId();
		}
	}

	private Fixture fixture(String timezone, LocalTime notifyAt, boolean enabled, boolean onboarded, int tokenCount) {
		User user = User.builder()
			.email("n-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("알림"))
			.provider(AuthProvider.EMAIL)
			.timezone(timezone)
			.build();
		if (onboarded) {
			user.completeOnboarding(null);
		}
		user = userRepository.saveAndFlush(user);
		userLevelRepository.saveAndFlush(UserLevel.builder()
			.userId(user.getId()).conceptTag(tag).level(LevelType.BEGINNER).build());
		settingRepository.saveAndFlush(UserNotificationSetting.builder()
			.userId(user.getId()).notifyAt(notifyAt).enabled(enabled).build());
		List<String> tokens = new ArrayList<>();
		for (int i = 0; i < tokenCount; i++) {
			String token = "tok-" + UUID.randomUUID();
			tokenRepository.saveAndFlush(UserFcmToken.builder().userId(user.getId()).token(token).build());
			tokens.add(token);
		}
		return new Fixture(user, tokens);
	}

	// 서울 09:00 알림, 온보딩 완료, 토큰 1개, 알림 켜짐
	private Fixture seoulUser() {
		return fixture("Asia/Seoul", LocalTime.of(9, 0), true, true, 1);
	}

	private Question saveQuestion(String content) {
		return questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag)
			.difficulty(LevelType.BEGINNER)
			.source(QuestionSource.PRESET)
			.content(content)
			.evaluationCriteria(Map.of("mustInclude", List.of("키워드"), "shouldInclude", List.of(), "commonMistakes", List.of()))
			.build());
	}

	private List<List<String>> sentTokenLists() {
		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<String>> captor = ArgumentCaptor.forClass(List.class);
		verify(pushSender, org.mockito.Mockito.atLeast(0)).send(captor.capture(), any());
		return captor.getAllValues();
	}

	@Test
	void 알림_시각이_된_사용자에게만_보낸다_타임존을_고려한다() {
		saveQuestion("질문");
		Fixture seoulDue = seoulUser();
		// 뉴욕은 지금 19:00(전날): 09:00 알림은 이미 10시간 지났으니 윈도우 밖이다
		Fixture newYorkPast = fixture("America/New_York", LocalTime.of(9, 0), true, true, 1);
		// 서울은 지금 09:00: 10:00 알림은 아직 아니다
		Fixture seoulLater = fixture("Asia/Seoul", LocalTime.of(10, 0), true, true, 1);
		// 뉴욕 19:00 알림은 지금이 그 시각이다
		Fixture newYorkDue = fixture("America/New_York", LocalTime.of(19, 0), true, true, 1);

		int sent = scheduler.run(NOW);

		assertThat(sent).isEqualTo(2);
		assertThat(sentTokenLists()).containsExactlyInAnyOrder(seoulDue.tokens(), newYorkDue.tokens());
		assertThat(sentTokenLists()).doesNotContain(newYorkPast.tokens(), seoulLater.tokens());
	}

	@Test
	void 알림_시각부터_윈도우_안이면_보내고_경계_시각은_제외한다() {
		saveQuestion("질문");
		Fixture inside = seoulUser();
		// 서울 09:29:59: 알림 시각(09:00)에서 29분 59초 지났다 → 윈도우(30분) 안
		assertThat(scheduler.run(Instant.parse("2030-01-15T00:29:59Z"))).isEqualTo(1);
		assertThat(sentTokenLists()).containsExactly(inside.tokens());

		Fixture boundary = seoulUser();
		// 서울 09:30:00: 정확히 30분이면 윈도우 밖이다(미만만 포함)
		assertThat(scheduler.run(Instant.parse("2030-01-15T00:30:00Z"))).isZero();
		assertThat(logRepository.existsByUserIdAndSentDate(boundary.userId(), SEOUL_DATE)).isFalse();
	}

	@Test
	void 서버가_정확한_분을_놓쳐도_윈도우_안에서_보낸다() {
		saveQuestion("질문");
		Fixture user = seoulUser();

		// 09:00 정각이 아니라 09:12에 처음 실행되어도 그날 알림이 사라지지 않는다
		int sent = scheduler.run(Instant.parse("2030-01-15T00:12:00Z"));

		assertThat(sent).isEqualTo(1);
		assertThat(sentTokenLists()).containsExactly(user.tokens());
	}

	@Test
	void 오늘_이미_발송한_사용자는_다시_보내지_않는다() {
		saveQuestion("질문");
		Fixture user = seoulUser();

		assertThat(scheduler.run(NOW)).isEqualTo(1);
		assertThat(scheduler.run(NOW.plusSeconds(60))).isZero();
		assertThat(scheduler.run(NOW.plusSeconds(600))).isZero();

		verify(pushSender, times(1)).send(any(), any());
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isTrue();
		assertThat(jdbcTemplate.queryForObject("select count(*) from notification_logs where user_id = ?",
			Integer.class, user.userId())).isEqualTo(1);
	}

	@Test
	void 다음_날에는_다시_보낸다() {
		saveQuestion("질문");
		Fixture user = seoulUser();

		assertThat(scheduler.run(NOW)).isEqualTo(1);
		assertThat(scheduler.run(NOW.plusSeconds(24 * 3600))).isEqualTo(1);

		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isTrue();
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE.plusDays(1))).isTrue();
	}

	@Test
	void 발송일은_사용자_타임존_기준_날짜다() {
		saveQuestion("질문");
		// UTC 날짜는 1월 15일이지만 뉴욕은 아직 1월 14일이다
		Fixture newYork = fixture("America/New_York", LocalTime.of(19, 0), true, true, 1);

		assertThat(scheduler.run(NOW)).isEqualTo(1);

		assertThat(logRepository.existsByUserIdAndSentDate(newYork.userId(), NEW_YORK_DATE)).isTrue();
		assertThat(logRepository.existsByUserIdAndSentDate(newYork.userId(), SEOUL_DATE)).isFalse();
	}

	@Test
	void 오늘의_질문_배정이_없으면_배정해서_보낸다() {
		Question question = saveQuestion("배정이 없던 사용자의 질문");
		Fixture user = seoulUser();
		assertThat(assignmentRepository.findByUserIdAndAssignedDate(user.userId(), SEOUL_DATE)).isEmpty();

		scheduler.run(NOW);

		// 사용자 타임존 날짜로 배정이 만들어지고, 이후 첫 조회도 같은 질문이다
		assertThat(assignmentRepository.findByUserIdAndAssignedDate(user.userId(), SEOUL_DATE))
			.get().extracting(DailyQuestionAssignment::getQuestionId).isEqualTo(question.getId());
		ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
		verify(pushSender).send(any(), message.capture());
		assertThat(message.getValue().data()).containsEntry("questionId", question.getId());
	}

	@Test
	void 이미_배정된_질문이_있으면_그_질문으로_보낸다() {
		saveQuestion("다른 질문 1");
		saveQuestion("다른 질문 2");
		Question assigned = saveQuestion("이미 배정된 질문");
		Fixture user = seoulUser();
		assignmentRepository.saveAndFlush(DailyQuestionAssignment.builder()
			.userId(user.userId()).questionId(assigned.getId()).assignedDate(SEOUL_DATE).build());

		scheduler.run(NOW);

		ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
		verify(pushSender).send(any(), message.capture());
		assertThat(message.getValue().data()).containsEntry("questionId", assigned.getId());
		assertThat(message.getValue().body()).isEqualTo("이미 배정된 질문");
	}

	@Test
	void 알림_내용은_제목_질문_앞_50자_data다() {
		// 50 코드 포인트를 넘고, 잘리는 경계에 이모지(서로게이트 쌍)가 있어도 깨지지 않는다
		String content = "가".repeat(49) + "😀" + "나".repeat(10);
		Question question = saveQuestion(content);
		seoulUser();

		scheduler.run(NOW);

		ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
		verify(pushSender).send(any(), message.capture());
		PushMessage sent = message.getValue();
		assertThat(sent.title()).isEqualTo("오늘의 질문이 도착했어요 ✏️");
		assertThat(sent.body()).isEqualTo("가".repeat(49) + "😀");
		assertThat(sent.body().codePointCount(0, sent.body().length())).isEqualTo(50);
		assertThat(sent.data()).containsOnly(Map.entry("type", "TODAY_QUESTION"), Map.entry("questionId", question.getId()));
	}

	@Test
	void 맞는_질문이_없는_사용자는_건너뛰고_발송_이력을_남기지_않는다() {
		// 이 분야에 질문을 만들지 않았다
		Fixture noQuestion = seoulUser();

		int sent = scheduler.run(NOW);

		assertThat(sent).isZero();
		verify(pushSender, never()).send(any(), any());
		assertThat(logRepository.existsByUserIdAndSentDate(noQuestion.userId(), SEOUL_DATE)).isFalse();
	}


	private Answer saveAnswer(Fixture fixture, Question question, LocalDate answeredDate) {
		return answerRepository.saveAndFlush(Answer.builder()
			.userId(fixture.userId()).questionId(question.getId()).content("이미 답변한 내용입니다")
			.answeredDate(answeredDate).build());
	}

	@Test
	void 오늘_이미_답변한_사용자는_알림_대상에서_제외한다() {
		Question question = saveQuestion("질문");
		Fixture answered = seoulUser();
		saveAnswer(answered, question, SEOUL_DATE);
		Fixture notAnswered = seoulUser();

		int sent = scheduler.run(NOW);

		assertThat(sent).isEqualTo(1);
		assertThat(sentTokenLists()).containsExactly(notAnswered.tokens());
		// 제외된 사용자는 오늘의 질문 배정도, 발송 이력도 만들지 않는다
		assertThat(assignmentRepository.findByUserIdAndAssignedDate(answered.userId(), SEOUL_DATE)).isEmpty();
		assertThat(logRepository.existsByUserIdAndSentDate(answered.userId(), SEOUL_DATE)).isFalse();
	}

	@Test
	void 어제_답변했거나_답변을_삭제한_사용자는_알림을_받는다() {
		Question question = saveQuestion("질문");
		Fixture answeredYesterday = seoulUser();
		saveAnswer(answeredYesterday, question, SEOUL_DATE.minusDays(1));
		Fixture deletedAnswer = seoulUser();
		Answer answer = saveAnswer(deletedAnswer, question, SEOUL_DATE);
		answer.softDelete();
		answerRepository.saveAndFlush(answer);

		int sent = scheduler.run(NOW);

		assertThat(sent).isEqualTo(2);
		assertThat(sentTokenLists()).containsExactlyInAnyOrder(answeredYesterday.tokens(), deletedAnswer.tokens());
	}

	@Test
	void 답변했는지는_사용자_타임존_기준_오늘로_판단한다() {
		Question question = saveQuestion("질문");
		// 지금 뉴욕은 1월 14일 19:00이다(UTC 날짜는 15일)
		Fixture answeredNewYorkToday = fixture("America/New_York", LocalTime.of(19, 0), true, true, 1);
		saveAnswer(answeredNewYorkToday, question, NEW_YORK_DATE);
		// 뉴욕의 "오늘"이 아닌 UTC 날짜(1월 15일)로 기록된 답변은 오늘 답변이 아니다
		Fixture answeredOtherDate = fixture("America/New_York", LocalTime.of(19, 0), true, true, 1);
		saveAnswer(answeredOtherDate, question, SEOUL_DATE);

		int sent = scheduler.run(NOW);

		assertThat(sent).isEqualTo(1);
		assertThat(sentTokenLists()).containsExactly(answeredOtherDate.tokens());
	}
	@Test
	void 같은_사용자와_날짜로_dispatch를_두_번_부르면_두_번째는_선점_실패로_보내지_않는다() {
		saveQuestion("질문");
		Fixture user = seoulUser();

		// 대상 조회(findDue)를 거치지 않고 선점 단계(insertIfAbsent)만 직접 검증한다
		assertThat(dispatcher.dispatch(user.userId(), "Asia/Seoul", NOW)).isEqualTo(NotificationDispatcher.Result.SENT);
		assertThat(dispatcher.dispatch(user.userId(), "Asia/Seoul", NOW.plusSeconds(60)))
			.isEqualTo(NotificationDispatcher.Result.ALREADY_CLAIMED);

		verify(pushSender, times(1)).send(any(), any());
		assertThat(jdbcTemplate.queryForObject("select count(*) from notification_logs where user_id = ?",
			Integer.class, user.userId())).isEqualTo(1);
	}

	@Test
	void 확정_실패_뒤_선점을_풀지_못하면_RELEASE_FAILED를_돌려주고_선점이_남는다() {
		saveQuestion("질문");
		Fixture user = seoulUser();
		doReturn(PushResult.allFailed(1)).when(pushSender).send(any(), any());
		// 선점 삽입은 실제 저장소가 하고, 이 사용자·날짜의 해제만 실패하게 한다(나머지 호출은 실제 저장소로 위임)
		NotificationLogRepository failingRelease = org.mockito.Mockito.mock(NotificationLogRepository.class,
			org.mockito.AdditionalAnswers.delegatesTo(logRepository));
		doThrow(new IllegalStateException("db")).when(failingRelease).release(user.userId(), SEOUL_DATE);
		NotificationDispatcher broken = new NotificationDispatcher(questionService, failingRelease, fcmService);

		assertThat(broken.dispatch(user.userId(), "Asia/Seoul", NOW))
			.isEqualTo(NotificationDispatcher.Result.RELEASE_FAILED);

		verify(failingRelease).release(user.userId(), SEOUL_DATE);
		// 해제하지 못했으니 선점 행이 그대로 남아 그날은 다시 시도하지 않는다
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isTrue();
	}

	@Test
	void 할당량_초과_429의_재시도_시각_전에는_보내지_않고_그_뒤에는_다시_보낸다() {
		saveQuestion("질문");
		Fixture user = seoulUser();
		Instant retryAt = NOW.plusSeconds(120);
		// 첫 호출은 429(Retry-After 120초), 이후는 성공
		doReturn(new PushResult(0, 1, List.of(), 0, retryAt)).doAnswer(invocation -> {
			List<String> tokens = invocation.getArgument(0);
			return new PushResult(tokens.size(), 0, List.of());
		}).when(pushSender).send(any(), any());

		// 확정 실패라 선점은 풀린다(재시도 가능)
		assertThat(dispatcher.dispatch(user.userId(), "Asia/Seoul", NOW)).isEqualTo(NotificationDispatcher.Result.RETRY_LATER);
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isFalse();

		// 알려 준 시각 전에는 FCM을 부르지도, 선점하지도 않는다
		assertThat(dispatcher.dispatch(user.userId(), "Asia/Seoul", NOW.plusSeconds(60)))
			.isEqualTo(NotificationDispatcher.Result.DEFERRED);
		assertThat(dispatcher.dispatch(user.userId(), "Asia/Seoul", retryAt.minusMillis(1)))
			.isEqualTo(NotificationDispatcher.Result.DEFERRED);
		verify(pushSender, times(1)).send(any(), any());
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isFalse();

		// 그 시각이 되면 다시 보낸다
		assertThat(dispatcher.dispatch(user.userId(), "Asia/Seoul", retryAt)).isEqualTo(NotificationDispatcher.Result.SENT);
		verify(pushSender, times(2)).send(any(), any());
	}

	@Test
	void 재시도_시각이_없는_확정_실패는_다음_주기에_바로_다시_시도한다() {
		saveQuestion("질문");
		Fixture user = seoulUser();
		doReturn(PushResult.allFailed(1)).doAnswer(invocation -> {
			List<String> tokens = invocation.getArgument(0);
			return new PushResult(tokens.size(), 0, List.of());
		}).when(pushSender).send(any(), any());

		assertThat(dispatcher.dispatch(user.userId(), "Asia/Seoul", NOW)).isEqualTo(NotificationDispatcher.Result.RETRY_LATER);
		assertThat(dispatcher.dispatch(user.userId(), "Asia/Seoul", NOW.plusSeconds(60)))
			.isEqualTo(NotificationDispatcher.Result.SENT);
	}

	@Test
	void 종료가_시작되면_남은_사용자를_선점하지_않고_순회를_멈춘다() {
		saveQuestion("질문");
		List<Fixture> users = new ArrayList<>(List.of(seoulUser(), seoulUser()));
		users.sort(java.util.Comparator.comparing(Fixture::userId));
		Fixture first = users.get(0);
		Fixture second = users.get(1);
		// 첫 사용자를 보내는 중에 종료가 시작된다(shutdownNow가 워커를 인터럽트한 것과 같은 상태)
		doAnswer(invocation -> {
			List<String> tokens = invocation.getArgument(0);
			if (tokens.equals(first.tokens())) {
				Thread.currentThread().interrupt();
			}
			return new PushResult(tokens.size(), 0, List.of());
		}).when(pushSender).send(any(), any());

		int sent;
		try {
			sent = scheduler.run(NOW);
		} finally {
			Thread.interrupted();
		}

		assertThat(sent).isEqualTo(1);
		assertThat(logRepository.existsByUserIdAndSentDate(first.userId(), SEOUL_DATE)).isTrue();
		// 계속하면 둘째 사용자를 선점한 뒤 발송이 즉시 중단되어 그날 알림이 사라진다
		assertThat(logRepository.existsByUserIdAndSentDate(second.userId(), SEOUL_DATE)).isFalse();
		verify(pushSender, times(1)).send(any(), any());
	}

	@Test
	void PostgreSQL이_모르는_시간대의_사용자는_대상에서_빠지고_다른_사용자의_조회를_막지_않는다() {
		saveQuestion("질문");
		// Java(ZoneId)는 알지만 PostgreSQL은 모르는 시간대(온보딩 검증은 Java 목록 기준이라 저장될 수 있다). 사용하는 DB가
		// 아는 이름이면 이 시나리오가 성립하지 않으므로 DB에 없는 후보를 골라 쓰고, 모두 알면 건너뛴다
		String unknown = java.util.stream.Stream.of("Asia/Calcutta", "Asia/Saigon", "US/Pacific", "Europe/Kiev")
			.filter(zone -> jdbcTemplate.queryForObject("select count(*) from pg_timezone_names where name = ?",
				Integer.class, zone) == 0)
			.findFirst().orElse(null);
		org.junit.jupiter.api.Assumptions.assumeTrue(unknown != null, "후보 시간대를 모두 아는 DB");
		Fixture unknownZone = fixture(unknown, LocalTime.of(0, 0), true, true, 1);
		Fixture normal = seoulUser();

		int sent = scheduler.run(NOW);

		assertThat(sent).isEqualTo(1);
		assertThat(sentTokenLists()).containsExactly(normal.tokens());
		assertThat(logRepository.existsByUserIdAndSentDate(unknownZone.userId(), SEOUL_DATE)).isFalse();
	}

	@Test
	void 서머타임이_있는_CET_같은_시간대_약어_이름은_Java와_어긋나므로_대상에서_뺀다() {
		saveQuestion("질문");
		// 2030-07-15 07:00Z: 파리는 서머타임(CEST)이라 현지 09:00. PostgreSQL은 CET을 서머타임 없는 약어(+01, 08:00)로 해석해
		// Java와 1시간 어긋난다. 어긋난 채로 두면 CET 사용자(알림 08:00)는 PostgreSQL에서는 막 알림 시각이라 대상이 된다
		Instant summer = Instant.parse("2030-07-15T07:00:00Z");
		Fixture cet = fixture("CET", LocalTime.of(8, 0), true, true, 1);
		Fixture paris = fixture("Europe/Paris", LocalTime.of(9, 0), true, true, 1);
		// 약어와 이름이 겹치지만 서머타임이 없어 결과가 같은 UTC는 계속 대상이다(약어 겹침을 모두 빼면 UTC 사용자가 끊긴다)
		Fixture utc = fixture("UTC", LocalTime.of(7, 0), true, true, 1);

		int sent = scheduler.run(summer);

		assertThat(sent).isEqualTo(2);
		assertThat(sentTokenLists()).containsExactlyInAnyOrder(paris.tokens(), utc.tokens());
		assertThat(logRepository.existsByUserIdAndSentDate(cet.userId(), LocalDate.of(2030, 7, 15))).isFalse();
	}

	@Test
	void 서머타임_전환일에는_현지_시각의_차가_아니라_실제_경과_시간으로_윈도우를_잰다() {
		saveQuestion("질문");
		// 뉴욕 2030-03-10 02:00(EST)에 03:00(EDT)로 건너뛴다. 알림 01:45(=06:45Z)에서 25분 뒤인 07:10Z는 현지 03:10으로,
		// 현지 시각의 차는 85분이지만 실제 경과는 25분이다
		Fixture user = fixture("America/New_York", LocalTime.of(1, 45), true, true, 1);

		// 실제 경과 29분 59초(07:14:59Z, 현지 03:14:59)는 윈도우 안이다
		assertThat(scheduler.run(Instant.parse("2030-03-10T07:14:59Z"))).isEqualTo(1);
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), LocalDate.of(2030, 3, 10))).isTrue();

		// 다른 사용자: 실제 경과가 정확히 30분(07:15Z)이면 일반 날짜처럼 제외한다
		Fixture boundary = fixture("America/New_York", LocalTime.of(1, 45), true, true, 1);
		assertThat(scheduler.run(Instant.parse("2030-03-10T07:15:00Z"))).isZero();
		assertThat(logRepository.existsByUserIdAndSentDate(boundary.userId(), LocalDate.of(2030, 3, 10))).isFalse();
	}

	@Test
	void 알림을_끈_사용자는_제외한다() {
		saveQuestion("질문");
		fixture("Asia/Seoul", LocalTime.of(9, 0), false, true, 1);

		assertThat(scheduler.run(NOW)).isZero();
		verify(pushSender, never()).send(any(), any());
	}

	@Test
	void 탈퇴한_사용자와_온보딩_전_사용자와_토큰이_없는_사용자는_제외한다() {
		saveQuestion("질문");
		Fixture withdrawn = seoulUser();
		User deleted = userRepository.findById(withdrawn.userId()).orElseThrow();
		deleted.softDelete();
		userRepository.saveAndFlush(deleted);
		fixture("Asia/Seoul", LocalTime.of(9, 0), true, false, 1);
		Fixture noToken = fixture("Asia/Seoul", LocalTime.of(9, 0), true, true, 0);

		assertThat(scheduler.run(NOW)).isZero();

		verify(pushSender, never()).send(any(), any());
		assertThat(logRepository.existsByUserIdAndSentDate(noToken.userId(), SEOUL_DATE)).isFalse();
	}

	@Test
	void 만료된_토큰은_삭제하고_나머지_토큰으로_발송은_성공으로_본다() {
		saveQuestion("질문");
		Fixture user = fixture("Asia/Seoul", LocalTime.of(9, 0), true, true, 3);
		String expired = user.tokens().get(1);
		doReturn(new PushResult(2, 1, List.of(expired))).when(pushSender).send(any(), any());

		assertThat(scheduler.run(NOW)).isEqualTo(1);

		assertThat(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(user.userId()))
			.extracting(UserFcmToken::getToken).containsExactlyInAnyOrder(user.tokens().get(0), user.tokens().get(2));
		// 한 기기 이상 보냈으니 오늘 발송 이력이 남아 다시 보내지 않는다
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isTrue();
		assertThat(scheduler.run(NOW.plusSeconds(60))).isZero();
	}

	@Test
	void 토큰이_모두_만료되면_토큰을_지우고_선점을_풀며_반복해서_부르지_않는다() {
		saveQuestion("질문");
		Fixture user = seoulUser();
		doReturn(new PushResult(0, 1, user.tokens())).when(pushSender).send(any(), any());

		assertThat(scheduler.run(NOW)).isZero();

		assertThat(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(user.userId())).isEmpty();
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isFalse();
		// 토큰이 없어졌으니 다음 주기에는 대상이 아니다(같은 사용자에게 계속 시도하지 않는다)
		assertThat(scheduler.run(NOW.plusSeconds(60))).isZero();
		verify(pushSender, times(1)).send(any(), any());
	}

	@Test
	void 모든_기기에_보내지_못하면_선점을_풀어_다음_주기에_다시_시도한다() {
		saveQuestion("질문");
		Fixture user = seoulUser();
		// FCM 일시 장애: 성공 0건, 토큰은 멀쩡하다
		doReturn(PushResult.allFailed(1)).when(pushSender).send(any(), any());

		assertThat(scheduler.run(NOW)).isZero();

		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isFalse();
		assertThat(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(user.userId())).hasSize(1);

		// 장애가 풀린 다음 주기에 보낸다
		doAnswer(invocation -> new PushResult(1, 0, List.of())).when(pushSender).send(any(), any());
		assertThat(scheduler.run(NOW.plusSeconds(60))).isEqualTo(1);
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isTrue();
	}

	@Test
	void 한_사용자의_발송이_예외로_실패해도_다른_사용자는_계속_보낸다() {
		saveQuestion("질문");
		Fixture failing = fixture("Asia/Seoul", LocalTime.of(8, 55), true, true, 1);
		Fixture healthy = seoulUser();
		doAnswer(invocation -> {
			List<String> tokens = invocation.getArgument(0);
			if (tokens.equals(failing.tokens())) {
				throw new IllegalStateException("FCM 호출 실패");
			}
			return new PushResult(tokens.size(), 0, List.of());
		}).when(pushSender).send(any(), any());

		int sent = scheduler.run(NOW);

		assertThat(sent).isEqualTo(1);
		// 실패한 사용자는 선점이 풀려 다음 주기에 다시 시도할 수 있고, 다른 사용자는 보내졌다
		assertThat(logRepository.existsByUserIdAndSentDate(failing.userId(), SEOUL_DATE)).isFalse();
		assertThat(logRepository.existsByUserIdAndSentDate(healthy.userId(), SEOUL_DATE)).isTrue();
		assertThat(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(failing.userId())).hasSize(1);
	}

	@Test
	void 페이지_크기보다_대상이_많아도_실패한_사용자_뒤의_사용자까지_한_주기에_모두_시도한다() {
		saveQuestion("질문");
		// 페이지 크기 2, 대상 5명 중 3명은 FCM 장애로 실패한다. 실패한 사용자가 앞쪽을 계속 차지해도 나머지가 밀리지 않아야 한다
		List<Fixture> users = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			users.add(seoulUser());
		}
		List<List<String>> failingTokens = users.stream().sorted(java.util.Comparator.comparing(Fixture::userId))
			.limit(3).map(Fixture::tokens).toList();
		doAnswer(invocation -> {
			List<String> tokens = invocation.getArgument(0);
			return failingTokens.contains(tokens) ? PushResult.allFailed(tokens.size())
				: new PushResult(tokens.size(), 0, List.of());
		}).when(pushSender).send(any(), any());
		NotificationScheduler paged = new NotificationScheduler(settingRepository, dispatcher, pushSender,
			new NotificationSchedulerProperties(Duration.ofMinutes(30), 2));

		int sent = paged.run(NOW);

		// user_id 순으로 앞의 3명이 실패해도 뒤의 2명까지 시도되어 보내졌다
		assertThat(sent).isEqualTo(2);
		verify(pushSender, times(5)).send(any(), any());
		for (Fixture user : users) {
			boolean failed = failingTokens.contains(user.tokens());
			assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isEqualTo(!failed);
		}
	}

	@Test
	void 대상으로_읽은_뒤_발송_전에_답변한_사용자에게는_보내지_않는다() {
		Question question = saveQuestion("질문");
		List<Fixture> users = new ArrayList<>(List.of(seoulUser(), seoulUser()));
		users.sort(java.util.Comparator.comparing(Fixture::userId));
		Fixture first = users.get(0);
		Fixture second = users.get(1);
		// 첫 사용자에게 보내는 동안 둘째 사용자가 답변한다(조회는 이미 끝난 뒤다)
		doAnswer(invocation -> {
			List<String> tokens = invocation.getArgument(0);
			if (tokens.equals(first.tokens())) {
				saveAnswer(second, question, SEOUL_DATE);
			}
			return new PushResult(tokens.size(), 0, List.of());
		}).when(pushSender).send(any(), any());

		int sent = scheduler.run(NOW);

		assertThat(sent).isEqualTo(1);
		assertThat(sentTokenLists()).containsExactly(first.tokens());
		assertThat(logRepository.existsByUserIdAndSentDate(second.userId(), SEOUL_DATE)).isFalse();
	}

	@Test
	void 대상으로_읽은_뒤_발송_전에_알림을_끈_사용자에게는_보내지_않는다() {
		saveQuestion("질문");
		List<Fixture> users = new ArrayList<>(List.of(seoulUser(), seoulUser()));
		users.sort(java.util.Comparator.comparing(Fixture::userId));
		Fixture first = users.get(0);
		Fixture second = users.get(1);
		doAnswer(invocation -> {
			List<String> tokens = invocation.getArgument(0);
			if (tokens.equals(first.tokens())) {
				jdbcTemplate.update("update user_notification_settings set enabled = false where user_id = ?",
					second.userId());
			}
			return new PushResult(tokens.size(), 0, List.of());
		}).when(pushSender).send(any(), any());

		int sent = scheduler.run(NOW);

		assertThat(sent).isEqualTo(1);
		assertThat(sentTokenLists()).containsExactly(first.tokens());
		assertThat(logRepository.existsByUserIdAndSentDate(second.userId(), SEOUL_DATE)).isFalse();
	}

	@Test
	void 보냈는지_알_수_없는_실패는_선점을_유지해_다시_보내지_않는다() {
		saveQuestion("질문");
		Fixture user = seoulUser();
		// 응답을 기다리다 끊겼다: FCM이 이미 처리했을 수 있다
		doReturn(PushResult.allUncertain(1)).when(pushSender).send(any(), any());

		assertThat(scheduler.run(NOW)).isZero();

		// 선점을 풀면 다음 주기에 같은 알림이 다시 가므로 유지한다. 토큰도 지우지 않는다
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isTrue();
		assertThat(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(user.userId())).hasSize(1);
		assertThat(scheduler.run(NOW.plusSeconds(60))).isZero();
		verify(pushSender, times(1)).send(any(), any());
	}

	@Test
	void 앞_사용자를_처리하는_사이_시각이_윈도우를_넘기면_뒤_사용자에게는_보내지_않는다() {
		saveQuestion("질문");
		List<Fixture> users = new ArrayList<>(List.of(seoulUser(), seoulUser()));
		users.sort(java.util.Comparator.comparing(Fixture::userId));
		Fixture first = users.get(0);
		Fixture second = users.get(1);
		AtomicReference<Instant> clock = new AtomicReference<>(NOW);
		// 첫 사용자 발송이 오래 걸려 서울 09:31이 되었다(알림 시각 09:00에서 31분, 윈도우 30분 밖)
		doAnswer(invocation -> {
			clock.set(NOW.plus(Duration.ofMinutes(31)));
			List<String> tokens = invocation.getArgument(0);
			return new PushResult(tokens.size(), 0, List.of());
		}).when(pushSender).send(any(), any());

		int sent = scheduler.run(clock::get);

		assertThat(sent).isEqualTo(1);
		assertThat(sentTokenLists()).containsExactly(first.tokens());
		assertThat(logRepository.existsByUserIdAndSentDate(second.userId(), SEOUL_DATE)).isFalse();
	}

	@Test
	void 사용자마다_새로_얻은_시각으로_재확인과_발송_이력을_만든다() {
		saveQuestion("질문");
		List<Fixture> users = new ArrayList<>(List.of(seoulUser(), seoulUser()));
		users.sort(java.util.Comparator.comparing(Fixture::userId));
		Fixture first = users.get(0);
		Fixture second = users.get(1);
		AtomicReference<Instant> clock = new AtomicReference<>(NOW);
		// 첫 사용자 발송에 5분이 걸렸다(둘째도 아직 윈도우 안이다)
		Instant later = NOW.plus(Duration.ofMinutes(5));
		doAnswer(invocation -> {
			clock.set(later);
			List<String> tokens = invocation.getArgument(0);
			return new PushResult(tokens.size(), 0, List.of());
		}).when(pushSender).send(any(), any());

		assertThat(scheduler.run(clock::get)).isEqualTo(2);

		// 첫 사용자는 주기 시작 시각, 둘째는 그 사이 흐른 현재 시각으로 선점한다(옛 시각을 재사용하지 않는다)
		assertThat(sentAt(first.userId())).isEqualTo(NOW);
		assertThat(sentAt(second.userId())).isEqualTo(later);
	}

	private Instant sentAt(String userId) {
		return jdbcTemplate.queryForObject("select sent_at from notification_logs where user_id = ?",
			java.sql.Timestamp.class, userId).toInstant();
	}

	@Test
	void 푸시_발송이_꺼져_있으면_대상을_찾지도_배정하지도_이력을_남기지도_않는다() {
		when(pushSender.isEnabled()).thenReturn(false);
		saveQuestion("질문");
		Fixture user = seoulUser();

		assertThat(scheduler.run(NOW)).isZero();

		verify(pushSender, never()).send(any(), any());
		assertThat(assignmentRepository.findByUserIdAndAssignedDate(user.userId(), SEOUL_DATE)).isEmpty();
		assertThat(logRepository.existsByUserIdAndSentDate(user.userId(), SEOUL_DATE)).isFalse();
		// 다시 켜지면 그날 알림이 사라지지 않고 보낸다
		when(pushSender.isEnabled()).thenReturn(true);
		assertThat(scheduler.run(NOW.plusSeconds(60))).isEqualTo(1);
	}
}
