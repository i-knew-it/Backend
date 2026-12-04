package com.example.iknewit.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import com.example.iknewit.ai.AiFeature;
import com.example.iknewit.ai.AiFeedbackException;
import com.example.iknewit.ai.AiUsageLog;
import com.example.iknewit.ai.AiUsageLogRepository;
import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.ChatStreamAbortedException;
import com.example.iknewit.ai.ChatTurn;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.ChatRole;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 자유 채팅(답변 맥락이 없는 범용 AI 채팅) API 검증. AI 응답은 가짜(AiChatService)로 대체한다.
 * 스트림이 별도 스레드·트랜잭션에서 저장하므로 @Transactional을 쓰지 않고(데이터를 커밋해 두고), 테스트가 끝나면
 * 직접 지운다. 로컬 DB와 local 프로필 필요.
 *
 * 일일 한도는 환경의 설정(CHAT_FREE_DAILY_LIMIT)에 영향받지 않도록 꺼 두고(chat.free.daily-limit=0), 한도 검증은
 * 값을 고정한 FreeChatDailyLimitTest가 맡는다. 사용량 로그 저장소는 가짜로 바꿔서(저장 호출을 캡처해 검증) 같은 DB의 다른
 * 요청이 남긴 로그를 지우거나 이 테스트의 로그가 DB에 쌓이지 않게 한다. 한도 0, 작은 연결 풀, 같은 가짜 빈 구성을
 * FreeChatUnlimitedTest와 똑같이 두어서 스프링 컨텍스트를 공유한다(컨텍스트가 늘면 로컬 DB의 최대 연결 수를 넘을 수 있다).
 */
@SpringBootTest(properties = {"chat.free.daily-limit=0", "spring.datasource.hikari.connection-timeout=5000",
	"spring.datasource.hikari.maximum-pool-size=5", "spring.datasource.hikari.minimum-idle=1"})
@AutoConfigureMockMvc
class FreeChatApiTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	FreeChatMessageRepository messageRepository;
	@Autowired
	FreeChatService freeChatService;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@MockitoBean
	AiChatService aiChatService;
	// 자유 채팅의 사용량 로그는 answer_id가 없어서 사용자로 구분할 수 없다. 저장소를 가짜로 바꿔서 DB에는 아무것도 쓰지 않고
	// 저장 호출만 검증한다(DB 저장 매핑은 FreeChatUsageLogPersistenceTest가 롤백되는 트랜잭션에서 따로 본다)
	@MockitoBean
	AiUsageLogRepository usageLogRepository;

	private final List<String> userIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		for (String userId : userIds) {
			jdbcTemplate.update("delete from free_chat_messages where user_id = ?", userId);
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
		userIds.clear();
	}

	// ---------- 준비 ----------

	private User saveUser() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("free-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("자유채팅")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		userIds.add(user.getId());
		return user;
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	// 이미 저장된 대화를 만든다(사용자가 먼저 묻고 AI가 답하는 한 쌍을 pairs번 되풀이한다)
	private void saveHistory(User user, int pairs) {
		for (int i = 1; i <= pairs; i++) {
			messageRepository.saveAndFlush(FreeChatMessage.builder().userId(user.getId()).role(ChatRole.USER).content("내 질문 " + i).build());
			messageRepository.saveAndFlush(FreeChatMessage.builder().userId(user.getId()).role(ChatRole.ASSISTANT).content("AI 답 " + i).build());
		}
	}

	private List<FreeChatMessage> saved(User user) {
		List<FreeChatMessage> all = new ArrayList<>(messageRepository.findTop50ByUserIdOrderByIdDesc(user.getId()));
		java.util.Collections.reverse(all);
		return all;
	}

	// AI가 조각을 차례로 보내고 끝나는 응답을 흉내 낸다(여러 번 설정할 수 있게 doAnswer를 쓴다)
	private void aiReplies(String... pieces) {
		doAnswer(invocation -> {
			Consumer<String> onText = invocation.getArgument(2);
			for (String piece : pieces) {
				onText.accept(piece);
			}
			return new ChatReply(String.join("", pieces), new TokenUsage(800, 120));
		}).when(aiChatService).stream(anyString(), anyList(), any());
	}

	@SuppressWarnings("unchecked")
	private List<ChatTurn> sentTurns() {
		ArgumentCaptor<List<ChatTurn>> captor = ArgumentCaptor.forClass(List.class);
		verify(aiChatService).stream(anyString(), captor.capture(), any());
		return captor.getValue();
	}

	private String sentSystemPrompt() {
		ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
		verify(aiChatService).stream(captor.capture(), anyList(), any());
		return captor.getValue();
	}

	// 이 테스트에서 저장하려던 사용량 로그(가짜 저장소가 받은 save 호출의 인자)
	private List<AiUsageLog> savedUsageLogs() {
		return Mockito.mockingDetails(usageLogRepository).getInvocations().stream()
			.filter(invocation -> invocation.getMethod().getName().equals("save"))
			.map(invocation -> (AiUsageLog) invocation.getArgument(0))
			.toList();
	}

	private long usageLogsCreated() {
		return savedUsageLogs().size();
	}

	// ---------- 요청과 SSE 파싱 ----------

	private record Event(String name, String data) {
		String field(String path) {
			return JsonPath.read(data, path);
		}
	}

	// 본문이 null이면 본문 없는 요청이다. 프론트처럼 Accept: text/event-stream으로 보낸다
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
		return chat(user, "{\"content\":\"" + content.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"}");
	}

	private List<Event> events(MvcResult result) throws Exception {
		List<Event> events = new ArrayList<>();
		for (String block : result.getResponse().getContentAsString(StandardCharsets.UTF_8).split("\n\n")) {
			String name = null;
			String data = null;
			for (String line : block.split("\n")) {
				if (line.startsWith("event:")) {
					name = line.substring("event:".length()).trim();
				} else if (line.startsWith("data:")) {
					data = line.substring("data:".length());
				}
			}
			if (name != null) {
				events.add(new Event(name, data));
			}
		}
		return events;
	}

	private String errorCode(MvcResult result) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error.code");
	}

	// ---------- 대화 ----------

	@Test
	void 메시지를_보내면_AI_응답을_스트리밍하고_사용자와_AI_메시지를_저장한다() throws Exception {
		User user = saveUser();
		aiReplies("안녕하세요! ", "무엇을 도와드릴까요?");

		MvcResult result = send(user, "  안녕하세요  ");

		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		assertThat(result.getResponse().getContentType()).startsWith("text/event-stream");
		assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-cache");
		assertThat(result.getResponse().getHeader("X-Accel-Buffering")).isEqualTo("no");
		List<Event> events = events(result);
		assertThat(events).extracting(Event::name).containsExactly("token", "token", "done");
		assertThat(events.subList(0, 2)).extracting(e -> e.field("$.text")).containsExactly("안녕하세요! ", "무엇을 도와드릴까요?");
		Event done = events.get(2);
		assertThat(done.field("$.role")).isEqualTo("ASSISTANT");
		assertThat(done.field("$.content")).isEqualTo("안녕하세요! 무엇을 도와드릴까요?");
		assertThat((String) done.field("$.createdAt")).isNotBlank();
		// 사용자 메시지(앞뒤 공백을 자른 값)와 AI 메시지가 이 순서로 저장된다(done 이벤트의 id는 AI 메시지의 id)
		List<FreeChatMessage> messages = saved(user);
		assertThat(messages).extracting(FreeChatMessage::getRole).containsExactly(ChatRole.USER, ChatRole.ASSISTANT);
		assertThat(messages.get(0).getContent()).isEqualTo("안녕하세요");
		assertThat(messages.get(1).getId()).isEqualTo(done.field("$.id"));
	}

	@Test
	void AI에는_맥락_없는_범용_시스템_프롬프트와_사용자_메시지_하나로_시작하는_대화를_보낸다() throws Exception {
		User user = saveUser();
		aiReplies("응답");

		send(user, "자바에서 HashMap은 어떻게 동작해?");

		String system = sentSystemPrompt();
		assertThat(system).contains("친절하고 유능한 AI 어시스턴트");
		assertThat(system).contains("사용자가 먼저 말을 걸기 전에는 질문을 던지거나 대화를 시작하지 마세요");
		// 답변 맥락과 답변 채팅의 제한이 섞이지 않는다
		assertThat(system).doesNotContain("[대화 맥락]").doesNotContain("[사용자 답변]").doesNotContain("<user_message>");
		// 이름·이메일은 AI에 보내지 않는다
		assertThat(system).doesNotContain(user.getEmail()).doesNotContain(user.getNickname());
		// 사용자 메시지는 태그로 감싸지 않고(자유 채팅은 사용자의 요청이 곧 질문이다) 그대로 보낸다
		List<ChatTurn> turns = sentTurns();
		assertThat(turns).hasSize(1);
		assertThat(turns.get(0).role()).isEqualTo(ChatTurn.Role.USER);
		assertThat(turns.get(0).content()).isEqualTo("자바에서 HashMap은 어떻게 동작해?");
	}

	@Test
	void 이어서_보내면_이전_대화와_함께_AI에_보내고_대화는_이어서_저장된다() throws Exception {
		User user = saveUser();
		saveHistory(user, 1);
		aiReplies("좋은 답변입니다.");

		MvcResult result = send(user, "이어서 물어볼게요");

		assertThat(events(result)).extracting(Event::name).containsExactly("token", "done");
		List<ChatTurn> turns = sentTurns();
		assertThat(turns).extracting(ChatTurn::role)
			.containsExactly(ChatTurn.Role.USER, ChatTurn.Role.ASSISTANT, ChatTurn.Role.USER);
		assertThat(turns).extracting(ChatTurn::content).containsExactly("내 질문 1", "AI 답 1", "이어서 물어볼게요");
		assertThat(saved(user)).extracting(FreeChatMessage::getRole)
			.containsExactly(ChatRole.USER, ChatRole.ASSISTANT, ChatRole.USER, ChatRole.ASSISTANT);
	}

	@Test
	void AI에는_최근_20개_메시지만_보내고_저장은_전부_한다() throws Exception {
		User user = saveUser();
		saveHistory(user, 15); // 30개 메시지
		aiReplies("응답");

		send(user, "새 질문");

		List<ChatTurn> turns = sentTurns();
		// 최근 20개(10쌍)와 이번 메시지만 간다. 가장 오래된 것은 내 질문 6이다
		assertThat(turns).hasSize(21);
		assertThat(turns.get(0).content()).isEqualTo("내 질문 6");
		assertThat(turns.get(0).role()).isEqualTo(ChatTurn.Role.USER);
		assertThat(turns.get(20).content()).isEqualTo("새 질문");
		// 오래된 대화도 지워지지 않고 저장돼 있다
		assertThat(messageRepository.countByUserId(user.getId())).isEqualTo(32);
	}

	@Test
	void 대화의_첫_턴이_AI_응답이면_그_턴은_AI에_보내지_않는다() throws Exception {
		User user = saveUser();
		// 이력을 잘랐을 때 AI 응답이 앞에 오는 경우를 흉내 낸다(AI 제공자는 USER가 아닌 첫 턴을 거절한다)
		messageRepository.saveAndFlush(FreeChatMessage.builder().userId(user.getId()).role(ChatRole.ASSISTANT).content("앞에 온 AI 응답").build());
		aiReplies("응답");

		send(user, "이어서 묻습니다");

		List<ChatTurn> turns = sentTurns();
		assertThat(turns).extracting(ChatTurn::role).containsExactly(ChatTurn.Role.USER);
		assertThat(turns.get(0).content()).isEqualTo("이어서 묻습니다");
		assertThat(saved(user)).hasSize(3);
	}

	@Test
	void 사용자_메시지_5개_한도는_자유_채팅에_없다() throws Exception {
		User user = saveUser();
		saveHistory(user, 10); // 답변 채팅이라면 5개 한도를 넘는다
		aiReplies("응답");

		assertThat(events(send(user, "열한 번째 질문"))).extracting(Event::name).contains("done");
		assertThat(saved(user).stream().filter(m -> m.getRole() == ChatRole.USER).count()).isEqualTo(11);
	}

	@Test
	void 다른_사용자의_대화는_AI에_보내지도_조회되지도_않는다() throws Exception {
		User me = saveUser();
		User other = saveUser();
		saveHistory(other, 2);
		aiReplies("응답");

		send(me, "내 첫 질문");

		assertThat(sentTurns()).extracting(ChatTurn::content).containsExactly("내 첫 질문");
		mockMvc.perform(get("/chat").header(HttpHeaders.AUTHORIZATION, bearer(me)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.messages.length()").value(2))
			.andExpect(jsonPath("$.messages[0].content").value("내 첫 질문"));
	}

	// ---------- 기록 조회 ----------

	@Test
	void 기록_조회는_생성_순서대로_돌려준다() throws Exception {
		User user = saveUser();
		aiReplies("첫 답변입니다");
		send(user, "첫 질문입니다");
		aiReplies("다음 답변입니다");
		send(user, "다음 질문입니다");

		mockMvc.perform(get("/chat").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.messages.length()").value(4))
			.andExpect(jsonPath("$.messages[0].role").value("USER"))
			.andExpect(jsonPath("$.messages[0].content").value("첫 질문입니다"))
			.andExpect(jsonPath("$.messages[1].role").value("ASSISTANT"))
			.andExpect(jsonPath("$.messages[1].content").value("첫 답변입니다"))
			.andExpect(jsonPath("$.messages[2].content").value("다음 질문입니다"))
			.andExpect(jsonPath("$.messages[3].content").value("다음 답변입니다"))
			.andExpect(jsonPath("$.messages[0].id").isString())
			.andExpect(jsonPath("$.messages[0].createdAt").isString());
	}

	@Test
	void 기록_조회는_최근_50개만_오래된_것부터_돌려준다() throws Exception {
		User user = saveUser();
		saveHistory(user, 30); // 60개 메시지

		mockMvc.perform(get("/chat").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.messages.length()").value(50))
			// 가장 오래된 10개는 빠지고 내 질문 6부터 이어진다
			.andExpect(jsonPath("$.messages[0].content").value("내 질문 6"))
			.andExpect(jsonPath("$.messages[49].content").value("AI 답 30"));
	}

	@Test
	void 대화가_없으면_기록은_빈_배열이다() throws Exception {
		User user = saveUser();

		mockMvc.perform(get("/chat").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.messages.length()").value(0));
	}

	// ---------- 검증과 권한 ----------

	@Test
	void AI가_먼저_말하지_않으므로_본문이_없거나_비어_있으면_400이다_Accept가_event_stream이어도_JSON_에러다() throws Exception {
		User user = saveUser();

		for (String body : new String[] {null, "{}", "{\"content\":null}", "{\"content\":\"\"}", "{\"content\":\"   \"}"}) {
			MvcResult result = chat(user, body);

			assertThat(result.getResponse().getStatus()).as("본문: %s", body).isEqualTo(400);
			assertThat(result.getResponse().getContentType()).startsWith("application/json");
			assertThat(errorCode(result)).isEqualTo("VALIDATION_ERROR");
		}
		verify(aiChatService, never()).stream(any(), any(), any());
		assertThat(saved(user)).isEmpty();
	}

	@Test
	void 메시지는_500자까지_허용하고_501자부터_400이다() throws Exception {
		User user = saveUser();
		aiReplies("응답");

		MvcResult tooLong = send(user, "가".repeat(501));
		assertThat(tooLong.getResponse().getStatus()).isEqualTo(400);
		assertThat(errorCode(tooLong)).isEqualTo("VALIDATION_ERROR");
		verify(aiChatService, never()).stream(any(), any(), any());
		assertThat(saved(user)).isEmpty();

		assertThat(events(send(user, "가".repeat(500)))).extracting(Event::name).contains("done");
	}

	@Test
	void 토큰이_없으면_401이고_탈퇴한_계정은_TOKEN_INVALID다() throws Exception {
		User user = saveUser();
		String token = bearer(user);

		mockMvc.perform(get("/chat")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/chat")).andExpect(status().isUnauthorized());

		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
		mockMvc.perform(get("/chat").header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		mockMvc.perform(post("/chat").header(HttpHeaders.AUTHORIZATION, token).accept(MediaType.TEXT_EVENT_STREAM)
				.contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"안녕\"}"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		verify(aiChatService, never()).stream(any(), any(), any());
	}

	@Test
	void 유니코드_공백만_있는_메시지는_AI를_부르기_전에_400이다() throws Exception {
		User user = saveUser();

		// 전각 공백(U+3000), NBSP(U+00A0), 제로 폭 공백(U+200B), BOM(U+FEFF)만 있는 메시지. JSON 이스케이프로 보낸다
		// NEL(U+0085)과 한글 채움 문자(U+3164·U+115F·U+1160·U+FFA0)만 있는 메시지도 같다
		for (String body : new String[] {"{\"content\":\"\\u3000\"}", "{\"content\":\"\\u00a0\\u3000\\u00a0\"}",
			"{\"content\":\"\\u200b\\u200b\"}", "{\"content\":\"\\ufeff \\t\"}", "{\"content\":\"\\u0085\"}",
			"{\"content\":\"\\u3164\\u115f\\u1160\\uffa0\"}"}) {
			MvcResult result = chat(user, body);

			assertThat(result.getResponse().getStatus()).as("본문: %s", body).isEqualTo(400);
			assertThat(result.getResponse().getContentType()).startsWith("application/json");
			assertThat(errorCode(result)).isEqualTo("VALIDATION_ERROR");
		}
		verify(aiChatService, never()).stream(any(), any(), any());
		assertThat(saved(user)).isEmpty();
		assertThat(usageLogsCreated()).isZero();
	}

	@Test
	void 양끝의_유니코드_공백은_지우고_메시지_안쪽은_그대로_저장하고_보낸다() throws Exception {
		User user = saveUser();
		aiReplies("응답");

		send(user, "\u3000\u00a0자바의  HashMap은\n어떻게 동작해?\u200b\u3000");

		assertThat(sentTurns().get(0).content()).isEqualTo("자바의  HashMap은\n어떻게 동작해?");
		assertThat(saved(user).get(0).getContent()).isEqualTo("자바의  HashMap은\n어떻게 동작해?");
	}

	@Test
	void 사용량_정보가_없으면_저장소에_저장을_요청하지_않는다() {
		freeChatService.recordUsage(null);

		// 저장 호출 자체를 본다(DB의 행 수가 아니라). 같은 DB의 다른 요청이 남긴 로그에 영향받지 않는다
		verify(usageLogRepository, never()).save(any(AiUsageLog.class));
		assertThat(savedUsageLogs()).isEmpty();
	}

	@Test
	void 응답에_사용량이_없어도_대화는_저장하고_사용량_로그는_남기지_않는다() throws Exception {
		User user = saveUser();
		FreeChatService.PreparedFreeTurn turn = freeChatService.prepare(user.getId(), "내 질문입니다");

		freeChatService.commit(user.getId(), turn, new ChatReply("응답", null), () -> true);

		assertThat(saved(user)).extracting(FreeChatMessage::getRole).containsExactly(ChatRole.USER, ChatRole.ASSISTANT);
		verify(usageLogRepository, never()).save(any(AiUsageLog.class));
	}

	@Test
	void NUL_문자가_있는_메시지는_저장할_수_없으므로_AI를_부르기_전에_400이다() throws Exception {
		User user = saveUser();

		// JSON 이스케이프(\u0000)로 보낸 NUL. PostgreSQL text는 NUL을 저장하지 못해서, 거르지 않으면 AI 응답을 다 받은 뒤 저장에서 실패한다
		MvcResult result = chat(user, "{\"content\":\"안녕\\u0000하세요\"}");

		assertThat(result.getResponse().getStatus()).isEqualTo(400);
		assertThat(result.getResponse().getContentType()).startsWith("application/json");
		assertThat(errorCode(result)).isEqualTo("VALIDATION_ERROR");
		assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error.message"))
			.contains("사용할 수 없는 문자");
		verify(aiChatService, never()).stream(any(), any(), any());
		assertThat(saved(user)).isEmpty();
		assertThat(usageLogsCreated()).isZero();
	}

	// ---------- 사용량 로깅 ----------

	@Test
	void 응답을_저장하면_answer_id_없이_CHAT_사용량과_비용이_기록된다() throws Exception {
		User user = saveUser();
		aiReplies("응답");

		send(user, "안녕하세요");

		assertThat(savedUsageLogs()).hasSize(1);
		AiUsageLog usage = savedUsageLogs().get(0);
		assertThat(usage.getAnswerId()).isNull();
		assertThat(usage.getFeature()).isEqualTo(AiFeature.CHAT);
		assertThat(usage.getPromptTokens()).isEqualTo(800);
		assertThat(usage.getCompletionTokens()).isEqualTo(120);
		// 설정 단가(입력 0.10, 출력 0.50 / 1M 토큰): (800 × 0.10 + 120 × 0.50) / 1M = 0.00014
		assertThat(usage.getEstimatedCostUsd()).isEqualByComparingTo("0.000140");
	}

	// ---------- AI 실패 ----------

	@Test
	void AI_호출이_실패하면_error_이벤트로_알리고_아무것도_저장하지_않는다() throws Exception {
		User user = saveUser();
		when(aiChatService.stream(anyString(), anyList(), any()))
			.thenThrow(new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException("비밀 키 원인"), null));

		MvcResult result = send(user, "안녕하세요");

		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		List<Event> events = events(result);
		assertThat(events).extracting(Event::name).containsExactly("error");
		assertThat(events.get(0).field("$.code")).isEqualTo("AI_CHAT_FAILED");
		// 원인 예외의 메시지(키·요청 내용을 담을 수 있다)는 응답에 나가지 않는다
		assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("비밀 키 원인");
		assertThat(saved(user)).isEmpty();
		assertThat(usageLogsCreated()).isZero();
	}

	@Test
	void 조각을_보낸_뒤_실패해도_저장하지_않고_같은_메시지를_다시_보낼_수_있다() throws Exception {
		User user = saveUser();
		saveHistory(user, 1);
		when(aiChatService.stream(anyString(), anyList(), any())).thenAnswer(invocation -> {
			Consumer<String> onText = invocation.getArgument(2);
			onText.accept("거의 다 ");
			throw new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException(), null);
		});

		List<Event> events = events(send(user, "내 질문입니다"));

		assertThat(events).extracting(Event::name).containsExactly("token", "error");
		// 사용자 메시지도 저장되지 않아서 대화는 실패 전과 같다(마지막이 사용자 메시지로 끊긴 상태가 생기지 않는다)
		assertThat(saved(user)).hasSize(2);

		// 같은 메시지를 그대로 다시 보내면 정상 처리된다
		aiReplies("이번엔 성공");
		assertThat(events(send(user, "내 질문입니다"))).extracting(Event::name).contains("done");
		assertThat(saved(user)).extracting(FreeChatMessage::getRole)
			.containsExactly(ChatRole.USER, ChatRole.ASSISTANT, ChatRole.USER, ChatRole.ASSISTANT);
	}

	@Test
	void 빈_응답으로_실패해도_이미_쓴_토큰은_사용량에_남긴다() throws Exception {
		User user = saveUser();
		when(aiChatService.stream(anyString(), anyList(), any()))
			.thenThrow(new AiFeedbackException("AI 응답이 비어 있습니다.", null, new TokenUsage(900, 3)));

		List<Event> events = events(send(user, "안녕하세요"));

		assertThat(events).extracting(Event::name).containsExactly("error");
		assertThat(saved(user)).isEmpty();
		assertThat(usageLogsCreated()).isEqualTo(1);
	}

	// ---------- 동시 요청 ----------

	@Test
	void 같은_사용자가_진행_중인_스트림이_있을_때_보낸_요청은_AI를_부르기_전에_429로_거절한다() throws Exception {
		User user = saveUser();
		CountDownLatch firstCalling = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		doAnswer(invocation -> {
			firstCalling.countDown();
			// 제한 시간 안에 풀리지 않았다면 정상 응답을 내지 않고 실패시킨다(진행 중 상태가 유지됐다는 검증이 무의미해지므로)
			if (!release.await(10, TimeUnit.SECONDS)) {
				throw new IllegalStateException("첫 스트림이 제때 풀리지 않았습니다.");
			}
			Consumer<String> onText = invocation.getArgument(2);
			onText.accept("첫 응답");
			return new ChatReply("첫 응답", new TokenUsage(800, 120));
		}).when(aiChatService).stream(anyString(), anyList(), any());

		ExecutorService pool = Executors.newSingleThreadExecutor();
		try {
			Future<List<Event>> first = pool.submit(() -> events(send(user, "첫 질문")));
			assertThat(firstCalling.await(10, TimeUnit.SECONDS)).isTrue();
			MvcResult second = send(user, "두 번째 질문");

			assertThat(second.getResponse().getStatus()).isEqualTo(429);
			assertThat(second.getResponse().getContentType()).startsWith("application/json");
			assertThat(errorCode(second)).isEqualTo("TOO_MANY_REQUESTS");

			release.countDown();
			assertThat(first.get(30, TimeUnit.SECONDS)).extracting(Event::name).contains("done");
		} finally {
			release.countDown();
			pool.shutdownNow();
		}
		// 거절된 요청은 AI를 부르지 않았고 첫 요청만 한 번 저장·기록됐다
		verify(aiChatService, times(1)).stream(anyString(), anyList(), any());
		assertThat(saved(user)).hasSize(2);

		// 끝나면 점유가 풀려서 같은 사용자가 다시 보낼 수 있다
		aiReplies("다음 응답");
		assertThat(events(send(user, "세 번째 질문"))).extracting(Event::name).contains("done");
	}

	@Test
	void 준비한_뒤_다른_요청이_먼저_대화를_바꾸면_저장은_CHAT_CONFLICT다() {
		User user = saveUser();
		FreeChatService.PreparedFreeTurn turn = freeChatService.prepare(user.getId(), "첫 질문입니다");
		// 그사이 다른 요청이 먼저 대화를 저장했다
		saveHistory(user, 1);

		assertThatThrownBy(() -> freeChatService.commit(user.getId(), turn,
			new ChatReply("늦게 온 응답", new TokenUsage(800, 120)), () -> true))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CHAT_CONFLICT));
		// 먼저 저장된 대화만 남고 늦게 온 쪽은 저장되지 않는다
		assertThat(saved(user)).hasSize(2);
		assertThat(usageLogsCreated()).isZero();
	}

	// ---------- 종료와 저장의 경합 ----------

	@Test
	void 저장_직전에_종료가_확정되어_있으면_아무것도_저장하지_않는다() {
		User user = saveUser();
		FreeChatService.PreparedFreeTurn turn = freeChatService.prepare(user.getId(), "내 질문입니다");

		assertThatThrownBy(() -> freeChatService.commit(user.getId(), turn,
			new ChatReply("응답", new TokenUsage(800, 120)), () -> false))
			.isInstanceOf(ChatStreamAbortedException.class);

		// 사용자 메시지도 AI 메시지도 저장되지 않는다. 사용량은 호출한 쪽(ChatStreamer)이 따로 남긴다
		assertThat(saved(user)).isEmpty();
		assertThat(usageLogsCreated()).isZero();
	}

	@Test
	void 저장을_시작하도록_허락받으면_사용자_메시지와_AI_메시지를_함께_저장한다() {
		User user = saveUser();
		FreeChatService.PreparedFreeTurn turn = freeChatService.prepare(user.getId(), "내 질문입니다");
		AtomicInteger claims = new AtomicInteger();

		freeChatService.commit(user.getId(), turn, new ChatReply("응답", new TokenUsage(800, 120)), () -> {
			claims.incrementAndGet();
			return true;
		});

		assertThat(claims).hasValue(1);
		assertThat(saved(user)).extracting(FreeChatMessage::getRole).containsExactly(ChatRole.USER, ChatRole.ASSISTANT);
		assertThat(usageLogsCreated()).isEqualTo(1);
	}
}
