package com.example.iknewit.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.ai.AiChatService;
import com.example.iknewit.ai.AiFeedbackException;
import com.example.iknewit.ai.AiUsageLogRepository;
import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 자유 채팅의 일일 사용 한도를 검증한다(한도를 3으로 낮춘 설정). 한도는 AI를 부르기 전에 횟수를 예약해서 세므로
 * 실패한 호출도 포함되고, 예약은 스트림 슬롯을 얻은 직후에 일어나서 진행 중인 스트림 때문에 거절될 요청은 예약하지 않는다.
 * AI는 가짜(AiChatService)로 대체한다.
 * 스트림이 별도 스레드·트랜잭션에서 저장하므로 @Transactional을 쓰지 않고, 테스트가 끝나면 데이터를 직접 지운다.
 * 로컬 DB와 local 프로필 필요.
 */
// 설정이 다른 클래스는 스프링 컨텍스트를 따로 캐시하고 컨텍스트마다 연결 풀이 연결을 잡아 둔다. 로컬 DB의 최대 연결 수(100)를
// 넘지 않도록 이 컨텍스트의 풀은 작게 둔다
@SpringBootTest(properties = {"chat.free.daily-limit=3", "spring.datasource.hikari.connection-timeout=5000",
	"spring.datasource.hikari.maximum-pool-size=5", "spring.datasource.hikari.minimum-idle=1"})
@AutoConfigureMockMvc
class FreeChatDailyLimitTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	// 실제 동작은 그대로 두고 호출만 지켜본다(진행 중인 스트림 때문에 거절될 요청은 예약을 시도하지 않는지 확인하는 데 쓴다)
	@MockitoSpyBean
	FreeChatUsageLimiter usageLimiter;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@MockitoBean
	AiChatService aiChatService;
	// 가짜 AI의 토큰 사용량 로그가 DB에 쌓이지 않도록 저장소를 가짜로 바꾼다(사용량 기록 자체는 FreeChatApiTest가 검증한다)
	@MockitoBean
	AiUsageLogRepository usageLogRepository;

	private final List<String> userIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		for (String userId : userIds) {
			jdbcTemplate.update("delete from free_chat_messages where user_id = ?", userId);
			jdbcTemplate.update("delete from free_chat_daily_usage where user_id = ?", userId);
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
		userIds.clear();
	}

	private User saveUser(String timezone) {
		User user = userRepository.saveAndFlush(User.builder()
			.email("limit-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("한도")).provider(AuthProvider.EMAIL).timezone(timezone).build());
		userIds.add(user.getId());
		return user;
	}

	private User saveUser() {
		return saveUser("Asia/Seoul");
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private void aiReplies(String text) {
		doAnswer(invocation -> {
			Consumer<String> onText = invocation.getArgument(2);
			onText.accept(text);
			return new ChatReply(text, new TokenUsage(800, 120));
		}).when(aiChatService).stream(anyString(), anyList(), any());
	}

	private MvcResult chat(User user, String body) throws Exception {
		var request = post("/chat").header(HttpHeaders.AUTHORIZATION, bearer(user)).accept(MediaType.TEXT_EVENT_STREAM);
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		MvcResult result = mockMvc.perform(request).andReturn();
		if (result.getRequest().isAsyncStarted()) {
			result.getAsyncResult(10_000); // 스트림이 끝날 때까지 기다린다
		}
		return result;
	}

	private MvcResult send(User user, String content) throws Exception {
		return chat(user, "{\"content\":\"" + content + "\"}");
	}

	private boolean done(MvcResult result) throws Exception {
		return result.getResponse().getStatus() == 200
			&& result.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("event:done");
	}

	private String errorCode(MvcResult result) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error.code");
	}

	private int countOf(User user, LocalDate date) {
		List<Integer> counts = jdbcTemplate.queryForList("select request_count from free_chat_daily_usage "
			+ "where user_id = ? and usage_date = ?", Integer.class, user.getId(), java.sql.Date.valueOf(date));
		return counts.isEmpty() ? 0 : counts.get(0);
	}

	private LocalDate today(String timezone) {
		return LocalDate.now(ZoneId.of(timezone));
	}

	@Test
	void 한도까지는_보낼_수_있고_넘으면_AI를_부르기_전에_429로_거절한다() throws Exception {
		User user = saveUser();
		aiReplies("응답");

		for (int i = 1; i <= 3; i++) {
			assertThat(done(send(user, "질문 " + i))).as("%d번째", i).isTrue();
		}
		MvcResult over = send(user, "네 번째 질문");

		assertThat(over.getResponse().getStatus()).isEqualTo(429);
		assertThat(over.getResponse().getContentType()).startsWith("application/json");
		assertThat(errorCode(over)).isEqualTo("CHAT_DAILY_LIMIT_EXCEEDED");
		assertThat(JsonPath.<String>read(over.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error.message"))
			.contains("내일 다시");
		// 거절된 요청은 AI를 부르지 않았고 대화에도 저장되지 않았다(세 번만 저장: 사용자·AI 6개)
		verify(aiChatService, times(3)).stream(anyString(), anyList(), any());
		assertThat(jdbcTemplate.queryForObject("select count(*) from free_chat_messages where user_id = ?", Integer.class,
			user.getId())).isEqualTo(6);
		assertThat(countOf(user, today("Asia/Seoul"))).isEqualTo(3);
	}

	@Test
	void 한도에_닿아도_기록_조회는_된다() throws Exception {
		User user = saveUser();
		aiReplies("응답");
		for (int i = 1; i <= 3; i++) {
			send(user, "질문 " + i);
		}
		assertThat(send(user, "네 번째").getResponse().getStatus()).isEqualTo(429);

		mockMvc.perform(get("/chat").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.messages.length()").value(6));
	}

	@Test
	void AI_호출이_실패한_요청도_횟수에_포함된다() throws Exception {
		User user = saveUser();
		when(aiChatService.stream(anyString(), anyList(), any()))
			.thenThrow(new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException(), null));

		for (int i = 1; i <= 3; i++) {
			// 호출이 실패해 아무것도 저장되지 않았어도 AI는 불렀으므로(토큰을 썼을 수 있다) 횟수를 쓴다
			assertThat(done(send(user, "질문 " + i))).isFalse();
		}

		assertThat(countOf(user, today("Asia/Seoul"))).isEqualTo(3);
		MvcResult over = send(user, "네 번째 질문");
		assertThat(over.getResponse().getStatus()).isEqualTo(429);
		assertThat(errorCode(over)).isEqualTo("CHAT_DAILY_LIMIT_EXCEEDED");
		verify(aiChatService, times(3)).stream(anyString(), anyList(), any());
	}

	@Test
	void 검증에_실패한_요청은_횟수를_쓰지_않는다() throws Exception {
		User user = saveUser();
		aiReplies("응답");

		// 본문 없음, 빈 값, 공백뿐, 유니코드 공백뿐(전각 공백·NBSP·제로 폭 공백), NUL 포함, 501자는 모두 AI를 부르기 전에 걸러진다
		for (String body : new String[] {null, "{}", "{\"content\":\"\"}", "{\"content\":\"   \"}",
			"{\"content\":\"\\u3000\\u00a0\\u200b\"}", "{\"content\":\"\\u0085\"}", "{\"content\":\"\\u3164\\u115f\\u1160\\uffa0\"}",
			"{\"content\":\"안녕\\u0000하세요\"}",
			"{\"content\":\"" + "가".repeat(501) + "\"}"}) {
			assertThat(chat(user, body).getResponse().getStatus()).as("본문: %s", body).isEqualTo(400);
		}

		assertThat(countOf(user, today("Asia/Seoul"))).isZero();
		verify(aiChatService, never()).stream(any(), any(), any());
		// 한도를 그대로 다 쓸 수 있다
		for (int i = 1; i <= 3; i++) {
			assertThat(done(send(user, "질문 " + i))).isTrue();
		}
	}

	@Test
	void 진행_중인_스트림이_있어서_거절될_요청은_횟수를_예약하지_않는다() throws Exception {
		User user = saveUser();
		CountDownLatch firstCalling = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		doAnswer(invocation -> {
			firstCalling.countDown();
			if (!release.await(10, TimeUnit.SECONDS)) {
				throw new IllegalStateException("첫 스트림이 제때 풀리지 않았습니다.");
			}
			Consumer<String> onText = invocation.getArgument(2);
			onText.accept("첫 응답");
			return new ChatReply("첫 응답", new TokenUsage(800, 120));
		}).when(aiChatService).stream(anyString(), anyList(), any());

		ExecutorService pool = Executors.newSingleThreadExecutor();
		try {
			Future<MvcResult> first = pool.submit(() -> send(user, "첫 질문"));
			assertThat(firstCalling.await(10, TimeUnit.SECONDS)).isTrue();

			// 첫 요청이 진행 중일 때 같은 사용자가 보낸 요청은 429(TOO_MANY_REQUESTS)로 거절된다
			MvcResult rejected = send(user, "두 번째 질문");
			assertThat(rejected.getResponse().getStatus()).isEqualTo(429);
			assertThat(errorCode(rejected)).isEqualTo("TOO_MANY_REQUESTS");
			// 스트림 슬롯을 먼저 얻고 나서 예약하므로, 슬롯을 못 얻은 두 번째 요청은 예약을 시도하지도 않는다(예약했다 되돌리는
			// 사이에 같은 사용자의 다른 요청이 잘못 한도 초과로 거절되는 일이 없다). 첫 요청의 1회만 남는다
			verify(usageLimiter, times(1)).reserve(user.getId());
			assertThat(countOf(user, today("Asia/Seoul"))).isEqualTo(1);

			release.countDown();
			assertThat(done(first.get(30, TimeUnit.SECONDS))).isTrue();
		} finally {
			release.countDown();
			pool.shutdownNow();
		}

		// 거절된 요청이 횟수를 먹지 않았으므로 남은 2회를 모두 쓸 수 있다
		aiReplies("응답");
		assertThat(done(send(user, "세 번째 질문"))).isTrue();
		assertThat(done(send(user, "네 번째 질문"))).isTrue();
		assertThat(send(user, "다섯 번째 질문").getResponse().getStatus()).isEqualTo(429);
		assertThat(countOf(user, today("Asia/Seoul"))).isEqualTo(3);
	}

	@Test
	void 사용자마다_따로_센다() throws Exception {
		User heavy = saveUser();
		User other = saveUser();
		aiReplies("응답");
		for (int i = 1; i <= 3; i++) {
			send(heavy, "질문 " + i);
		}
		assertThat(send(heavy, "네 번째").getResponse().getStatus()).isEqualTo(429);

		assertThat(done(send(other, "다른 사용자의 질문"))).isTrue();
		assertThat(countOf(other, today("Asia/Seoul"))).isEqualTo(1);
	}

	@Test
	void 날짜가_바뀌면_횟수가_새로_시작한다() throws Exception {
		User user = saveUser();
		aiReplies("응답");
		for (int i = 1; i <= 3; i++) {
			send(user, "질문 " + i);
		}
		assertThat(send(user, "네 번째").getResponse().getStatus()).isEqualTo(429);

		// 어제 쓴 것으로 바꾸면(날짜가 하루 지난 상황) 오늘은 다시 처음부터 쓴다
		jdbcTemplate.update("update free_chat_daily_usage set usage_date = usage_date - 1 where user_id = ?", user.getId());

		assertThat(done(send(user, "오늘의 첫 질문"))).isTrue();
		assertThat(countOf(user, today("Asia/Seoul"))).isEqualTo(1);
	}

	@Test
	void 날짜는_사용자_타임존을_기준으로_센다() throws Exception {
		User seoul = saveUser("Asia/Seoul");
		User honolulu = saveUser("Pacific/Honolulu");
		aiReplies("응답");

		send(seoul, "서울의 질문");
		send(honolulu, "호놀룰루의 질문");

		assertThat(countOf(seoul, today("Asia/Seoul"))).isEqualTo(1);
		assertThat(countOf(honolulu, today("Pacific/Honolulu"))).isEqualTo(1);
	}

	@Test
	void 동시에_많은_요청이_와도_한도를_넘기지_못한다() throws Exception {
		User user = saveUser();
		int attempts = 12;
		ExecutorService pool = Executors.newFixedThreadPool(attempts);
		CountDownLatch ready = new CountDownLatch(attempts);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<Boolean>> futures = new ArrayList<>();
			for (int i = 0; i < attempts; i++) {
				Callable<Boolean> task = () -> {
					ready.countDown();
					start.await();
					try {
						return usageLimiter.reserve(user.getId()).isPresent();
					} catch (com.example.iknewit.common.exception.ApiException e) {
						return false;
					}
				};
				futures.add(pool.submit(task));
			}
			ready.await();
			start.countDown();
			int granted = 0;
			for (Future<Boolean> future : futures) {
				if (future.get(30, TimeUnit.SECONDS)) {
					granted++;
				}
			}

			// 한 번의 원자적 증가라서 정확히 한도(3)만큼만 허락된다
			assertThat(granted).isEqualTo(3);
			assertThat(countOf(user, today("Asia/Seoul"))).isEqualTo(3);
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	void 되돌려도_0_아래로_내려가지_않고_되돌린_만큼_다시_쓸_수_있다() {
		User user = saveUser();

		var reservation = usageLimiter.reserve(user.getId()).orElseThrow();
		usageLimiter.release(reservation);
		usageLimiter.release(reservation); // 이미 0이어도 음수가 되지 않는다

		assertThat(countOf(user, today("Asia/Seoul"))).isZero();
		for (int i = 0; i < 3; i++) {
			usageLimiter.reserve(user.getId());
		}
		assertThat(countOf(user, today("Asia/Seoul"))).isEqualTo(3);
	}
}
