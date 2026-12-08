package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다.
// NotificationSchedulerTest와 같은 구성(가짜 PushSender, 같은 속성)이라 스프링 컨텍스트를 공유한다
@SpringBootTest(properties = {"spring.datasource.hikari.maximum-pool-size=5", "spring.datasource.hikari.minimum-idle=1"})
@AutoConfigureMockMvc
@Transactional
class NotificationApiTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserFcmTokenRepository tokenRepository;
	@Autowired
	UserNotificationSettingRepository settingRepository;
	@Autowired
	JwtProvider jwtProvider;
	@MockitoBean
	PushSender pushSender;

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("na-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("알림API"))
			.provider(AuthProvider.EMAIL)
			.build());
	}

	// 온보딩을 마친 사용자(알림 설정 행이 있다)
	private User userWithSetting(boolean enabled, LocalTime notifyAt) {
		User user = saveUser();
		settingRepository.saveAndFlush(UserNotificationSetting.builder()
			.userId(user.getId()).notifyAt(notifyAt).enabled(enabled).build());
		return user;
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions registerToken(User user, String json) throws Exception {
		return mockMvc.perform(post("/notifications/fcm-token")
			.header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions registerToken(User user, String token, String deviceInfo) throws Exception {
		String device = deviceInfo == null ? "null" : "\"" + deviceInfo + "\"";
		return registerToken(user, "{\"token\":\"" + token + "\",\"deviceInfo\":" + device + "}");
	}

	private List<String> tokensOf(User user) {
		return tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(user.getId()).stream()
			.map(UserFcmToken::getToken).toList();
	}

	private ResultActions patchSettings(User user, String json) throws Exception {
		return mockMvc.perform(patch("/notifications/settings")
			.header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	// ----- FCM 토큰 등록 -----

	@Test
	void 토큰을_등록하면_저장된다() throws Exception {
		User user = saveUser();
		String token = "tok-" + UUID.randomUUID();

		registerToken(user, token, "Chrome on Windows").andExpect(status().isOk());

		assertThat(tokensOf(user)).containsExactly(token);
		assertThat(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(user.getId()).get(0).getDeviceInfo())
			.isEqualTo("Chrome on Windows");
	}

	@Test
	void 같은_토큰을_다시_등록해도_하나만_있고_기기_정보가_갱신된다() throws Exception {
		User user = saveUser();
		String token = "tok-" + UUID.randomUUID();

		registerToken(user, token, "첫 기기 이름").andExpect(status().isOk());
		registerToken(user, token, "바뀐 기기 이름").andExpect(status().isOk());

		List<UserFcmToken> tokens = tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(user.getId());
		assertThat(tokens).hasSize(1);
		assertThat(tokens.get(0).getDeviceInfo()).isEqualTo("바뀐 기기 이름");
	}

	@Test
	void 기기_정보는_선택이고_토큰_앞뒤_공백은_지운다() throws Exception {
		User user = saveUser();
		String token = "tok-" + UUID.randomUUID();

		registerToken(user, "{\"token\":\"  " + token + "  \"}").andExpect(status().isOk());

		assertThat(tokensOf(user)).containsExactly(token);
		assertThat(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(user.getId()).get(0).getDeviceInfo()).isNull();
	}

	@Test
	void 사용자당_토큰은_5개이고_넘으면_가장_오래된_것부터_지운다() throws Exception {
		User user = saveUser();
		List<String> tokens = java.util.stream.IntStream.range(0, 6).mapToObj(i -> "tok-" + i + "-" + UUID.randomUUID()).toList();

		for (int i = 0; i < 5; i++) {
			registerToken(user, tokens.get(i), null).andExpect(status().isOk());
		}
		assertThat(tokensOf(user)).hasSize(5);
		// 가장 오래된 첫 토큰을 다시 등록하면 갱신되어 가장 최근이 된다(자주 쓰는 기기는 밀려나지 않는다)
		registerToken(user, tokens.get(0), null).andExpect(status().isOk());
		registerToken(user, tokens.get(5), null).andExpect(status().isOk());

		assertThat(tokensOf(user)).hasSize(5)
			.doesNotContain(tokens.get(1))
			.contains(tokens.get(0), tokens.get(2), tokens.get(3), tokens.get(4), tokens.get(5));
	}

	@Test
	void 다른_사용자가_쓰던_토큰을_등록하면_지금_사용자_것으로_옮겨진다() throws Exception {
		User first = saveUser();
		User second = saveUser();
		String token = "tok-" + UUID.randomUUID();
		registerToken(first, token, "공용 PC").andExpect(status().isOk());

		registerToken(second, token, "공용 PC").andExpect(status().isOk());

		assertThat(tokensOf(first)).isEmpty();
		assertThat(tokensOf(second)).containsExactly(token);
	}

	@Test
	void 토큰이_없거나_비었거나_너무_길면_400이다() throws Exception {
		User user = saveUser();

		registerToken(user, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		registerToken(user, "{\"token\":\"   \"}").andExpect(status().isBadRequest());
		registerToken(user, "x".repeat(513), null).andExpect(status().isBadRequest());
		registerToken(user, "tok", "d".repeat(256)).andExpect(status().isBadRequest());
		// 경계: 512자는 허용
		registerToken(user, "x".repeat(512), null).andExpect(status().isOk());
	}

	@Test
	void NUL_문자가_있으면_저장하지_않고_400이다() throws Exception {
		User user = saveUser();

		// PostgreSQL은 NUL을 저장하지 못해 거르지 않으면 500이 된다
		registerToken(user, "{\"token\":\"ab\\u0000cd\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		registerToken(user, "{\"token\":\"tok\",\"deviceInfo\":\"d\\u0000d\"}").andExpect(status().isBadRequest());

		assertThat(tokensOf(user)).isEmpty();
	}

	@Test
	void 토큰_등록은_로그인이_필요하다() throws Exception {
		mockMvc.perform(post("/notifications/fcm-token").contentType(MediaType.APPLICATION_JSON)
			.content("{\"token\":\"tok\"}")).andExpect(status().isUnauthorized());
	}

	// ----- FCM 토큰 삭제 -----

	private ResultActions deleteToken(User user, String json) throws Exception {
		return mockMvc.perform(delete("/notifications/fcm-token")
			.header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	void 본인_토큰을_삭제하면_그_토큰만_지워진다() throws Exception {
		User user = saveUser();
		String mine = "tok-" + UUID.randomUUID();
		String other = "tok-" + UUID.randomUUID();
		registerToken(user, mine, null).andExpect(status().isOk());
		registerToken(user, other, null).andExpect(status().isOk());

		deleteToken(user, "{\"token\":\"" + mine + "\"}").andExpect(status().isNoContent());

		assertThat(tokensOf(user)).containsExactly(other);
	}

	@Test
	void 토큰_앞뒤_공백은_지우고_삭제한다() throws Exception {
		User user = saveUser();
		String token = "tok-" + UUID.randomUUID();
		registerToken(user, token, null).andExpect(status().isOk());

		deleteToken(user, "{\"token\":\"  " + token + "  \"}").andExpect(status().isNoContent());

		assertThat(tokensOf(user)).isEmpty();
	}

	@Test
	void 없는_토큰을_삭제해도_에러_없이_성공하고_다른_토큰은_그대로다() throws Exception {
		User user = saveUser();
		String kept = "tok-" + UUID.randomUUID();
		registerToken(user, kept, null).andExpect(status().isOk());

		deleteToken(user, "{\"token\":\"nothing-" + UUID.randomUUID() + "\"}").andExpect(status().isNoContent());

		assertThat(tokensOf(user)).containsExactly(kept);
	}

	@Test
	void 다른_사용자_소유_토큰은_삭제되지_않고_성공으로_응답한다() throws Exception {
		User owner = saveUser();
		User stranger = saveUser();
		String token = "tok-" + UUID.randomUUID();
		registerToken(owner, token, null).andExpect(status().isOk());

		// 응답(204)은 없는 토큰을 지울 때와 같아서 남의 토큰이 있는지 알 수 없다
		deleteToken(stranger, "{\"token\":\"" + token + "\"}").andExpect(status().isNoContent());

		assertThat(tokensOf(owner)).containsExactly(token);
	}

	@Test
	void 토큰이_없거나_비었거나_NUL이_있으면_삭제도_400이다() throws Exception {
		User user = saveUser();
		String kept = "tok-" + UUID.randomUUID();
		registerToken(user, kept, null).andExpect(status().isOk());

		deleteToken(user, "{}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		deleteToken(user, "{\"token\":\"   \"}").andExpect(status().isBadRequest());
		deleteToken(user, "{\"token\":\"ab\\u0000cd\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

		assertThat(tokensOf(user)).containsExactly(kept);
	}

	@Test
	void 토큰_삭제는_로그인이_필요하다() throws Exception {
		mockMvc.perform(delete("/notifications/fcm-token").contentType(MediaType.APPLICATION_JSON)
			.content("{\"token\":\"tok\"}")).andExpect(status().isUnauthorized());
	}

	// ----- 알림 설정 -----

	@Test
	void 알림_설정을_조회한다() throws Exception {
		User user = userWithSetting(true, LocalTime.of(9, 30));

		mockMvc.perform(get("/notifications/settings").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled").value(true))
			.andExpect(jsonPath("$.notifyAt").value("09:30"));
	}

	@Test
	void 값을_보낸_항목만_바꾼다() throws Exception {
		User user = userWithSetting(true, LocalTime.of(9, 0));

		patchSettings(user, "{\"enabled\":false}").andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.notifyAt").value("09:00"));
		patchSettings(user, "{\"notifyAt\":\"21:15\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.notifyAt").value("21:15"));
		patchSettings(user, "{\"enabled\":true,\"notifyAt\":\"07:45\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.notifyAt").value("07:45"));

		UserNotificationSetting saved = settingRepository.findByUserId(user.getId()).orElseThrow();
		assertThat(saved.isEnabled()).isTrue();
		assertThat(saved.getNotifyAt()).isEqualTo(LocalTime.of(7, 45));
	}

	@Test
	void 알림_시각의_초는_버린다() throws Exception {
		User user = userWithSetting(true, LocalTime.of(9, 0));

		patchSettings(user, "{\"notifyAt\":\"10:20:45\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.notifyAt").value("10:20"));

		assertThat(settingRepository.findByUserId(user.getId()).orElseThrow().getNotifyAt()).isEqualTo(LocalTime.of(10, 20));
	}

	@Test
	void 보낸_값이_없으면_아무것도_바꾸지_않는다() throws Exception {
		User user = userWithSetting(true, LocalTime.of(9, 0));

		patchSettings(user, "{}").andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.notifyAt").value("09:00"));
	}

	@Test
	void 잘못된_시각_형식은_400이다() throws Exception {
		User user = userWithSetting(true, LocalTime.of(9, 0));

		patchSettings(user, "{\"notifyAt\":\"25:99\"}").andExpect(status().isBadRequest());
		patchSettings(user, "{\"notifyAt\":\"아침\"}").andExpect(status().isBadRequest());

		assertThat(settingRepository.findByUserId(user.getId()).orElseThrow().getNotifyAt()).isEqualTo(LocalTime.of(9, 0));
	}

	@Test
	void 온보딩_전이라_설정이_없으면_403이다() throws Exception {
		User user = saveUser();

		mockMvc.perform(get("/notifications/settings").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ONBOARDING_REQUIRED"));
		patchSettings(user, "{\"enabled\":true}").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("ONBOARDING_REQUIRED"));
	}

	@Test
	void 탈퇴한_사용자는_401이다() throws Exception {
		User user = userWithSetting(true, LocalTime.of(9, 0));
		user.softDelete();
		userRepository.saveAndFlush(user);

		mockMvc.perform(get("/notifications/settings").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isUnauthorized());
		registerToken(user, "tok-" + UUID.randomUUID(), null).andExpect(status().isUnauthorized());
	}

	@Test
	void 설정_조회와_변경은_로그인이_필요하다() throws Exception {
		mockMvc.perform(get("/notifications/settings")).andExpect(status().isUnauthorized());
		mockMvc.perform(patch("/notifications/settings").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
	}
}
