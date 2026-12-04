package com.example.iknewit.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.iknewit.ai.AiChatService;
import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 한도를 끈 설정(chat.free.daily-limit=0, 로컬 개발·테스트용)에서는 횟수를 세지도 거절하지도 않는지 검증한다.
 * 로컬 DB와 local 프로필 필요.
 */
// 설정이 다른 클래스는 스프링 컨텍스트를 따로 캐시하고 컨텍스트마다 연결 풀이 연결을 잡아 둔다. 로컬 DB의 최대 연결 수(100)를
// 넘지 않도록 이 컨텍스트의 풀은 작게 둔다
@SpringBootTest(properties = {"chat.free.daily-limit=0", "spring.datasource.hikari.maximum-pool-size=3",
	"spring.datasource.hikari.minimum-idle=1"})
@AutoConfigureMockMvc
class FreeChatUnlimitedTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	FreeChatUsageLimiter usageLimiter;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@MockitoBean
	AiChatService aiChatService;

	private String userId;

	@AfterEach
	void cleanUp() {
		if (userId != null) {
			jdbcTemplate.update("delete from free_chat_messages where user_id = ?", userId);
			jdbcTemplate.update("delete from free_chat_daily_usage where user_id = ?", userId);
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
	}

	@Test
	void 한도가_꺼져_있으면_횟수를_세지도_거절하지도_않는다() throws Exception {
		User user = userRepository.saveAndFlush(User.builder()
			.email("unlimited-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("무한")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		userId = user.getId();
		doAnswer(invocation -> {
			Consumer<String> onText = invocation.getArgument(2);
			onText.accept("응답");
			return new ChatReply("응답", new TokenUsage(800, 120));
		}).when(aiChatService).stream(anyString(), anyList(), any());

		// 기본 한도(30)보다 많이 보내도 모두 처리된다
		for (int i = 1; i <= 35; i++) {
			MvcResult result = mockMvc.perform(post("/chat")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtProvider.createAccessToken(userId))
				.accept(MediaType.TEXT_EVENT_STREAM).contentType(MediaType.APPLICATION_JSON)
				.content("{\"content\":\"질문 " + i + "\"}")).andReturn();
			result.getAsyncResult(10_000);
			assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).as("%d번째", i).contains("event:done");
		}

		// 횟수는 기록하지 않는다
		assertThat(jdbcTemplate.queryForObject("select count(*) from free_chat_daily_usage where user_id = ?", Integer.class,
			userId)).isZero();
		assertThat(usageLimiter.reserve(userId)).isEmpty();
	}
}
