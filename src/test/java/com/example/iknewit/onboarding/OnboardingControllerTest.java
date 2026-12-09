package com.example.iknewit.onboarding;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.notification.UserNotificationSetting;
import com.example.iknewit.notification.UserNotificationSettingRepository;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserLevel;
import com.example.iknewit.user.UserLevelRepository;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserStreak;
import com.example.iknewit.user.UserStreakRepository;
import java.time.LocalTime;
import java.util.List;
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
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OnboardingControllerTest {

	private static final String VALID_BODY = """
		{"fields":[{"conceptTag":"OS","level":"BEGINNER"},{"conceptTag":"Network","level":"ELEMENTARY"},
		{"conceptTag":"DB","level":"INTERMEDIATE"}],"notifyAt":"09:00","timezone":"Asia/Seoul"}""";

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserLevelRepository userLevelRepository;
	@Autowired
	UserNotificationSettingRepository notificationSettingRepository;
	@Autowired
	UserStreakRepository userStreakRepository;
	@Autowired
	JwtProvider jwtProvider;

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("onb-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("온보딩"))
			.provider(AuthProvider.EMAIL)
			.build());
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions complete(User user, String body) throws Exception {
		return mockMvc.perform(post("/onboarding/complete")
			.header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	private ResultActions fetchStatus(User user) throws Exception {
		return mockMvc.perform(get("/onboarding/status").header(HttpHeaders.AUTHORIZATION, bearer(user)));
	}

	@Test
	void 탈퇴한_계정의_토큰은_유효해도_온보딩_상태와_완료가_401이고_아무것도_저장되지_않는다() throws Exception {
		User user = saveUser();
		String token = bearer(user);
		user.softDelete();
		userRepository.saveAndFlush(user);

		mockMvc.perform(get("/onboarding/status").header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		mockMvc.perform(post("/onboarding/complete").header(HttpHeaders.AUTHORIZATION, token)
				.contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));

		assertThat(userLevelRepository.findByUserId(user.getId())).isEmpty();
		assertThat(notificationSettingRepository.findByUserId(user.getId())).isEmpty();
		assertThat(userStreakRepository.findByUserId(user.getId())).isEmpty();
	}

	@Test
	void 온보딩_전에는_완료_여부가_false다() throws Exception {
		fetchStatus(saveUser())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.completed").value(false));
	}

	@Test
	void 온보딩을_완료하면_상태가_true가_되고_설정이_저장된다() throws Exception {
		User user = saveUser();

		complete(user, VALID_BODY)
			.andExpect(status().isOk())
			.andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEmpty());

		fetchStatus(user).andExpect(jsonPath("$.completed").value(true));

		List<UserLevel> levels = userLevelRepository.findByUserId(user.getId());
		assertThat(levels).extracting(UserLevel::getConceptTag, UserLevel::getLevel)
			.containsExactlyInAnyOrder(
				org.assertj.core.groups.Tuple.tuple("OS", LevelType.BEGINNER),
				org.assertj.core.groups.Tuple.tuple("Network", LevelType.ELEMENTARY),
				org.assertj.core.groups.Tuple.tuple("DB", LevelType.INTERMEDIATE));

		UserNotificationSetting setting = notificationSettingRepository.findByUserId(user.getId()).orElseThrow();
		assertThat(setting.isEnabled()).isTrue();
		assertThat(setting.getNotifyAt()).isEqualTo(LocalTime.of(9, 0));

		UserStreak streak = userStreakRepository.findByUserId(user.getId()).orElseThrow();
		assertThat(streak.getCurrentStreak()).isZero();
		assertThat(streak.getLongestStreak()).isZero();
	}

	@Test
	void 타임존이_저장된다() throws Exception {
		User user = saveUser();

		complete(user, """
			{"fields":[{"conceptTag":"Java","level":"BEGINNER"}],"notifyAt":"21:30","timezone":"America/New_York"}""")
			.andExpect(status().isOk());

		assertThat(userRepository.findById(user.getId()).orElseThrow().getTimezone()).isEqualTo("America/New_York");
		assertThat(notificationSettingRepository.findByUserId(user.getId()).orElseThrow().getNotifyAt())
			.isEqualTo(LocalTime.of(21, 30));
	}

	@Test
	void 타임존을_보내지_않으면_기존_값을_유지한다() throws Exception {
		User user = saveUser();

		complete(user, """
			{"fields":[{"conceptTag":"Java","level":"BEGINNER"}],"notifyAt":"09:00"}""")
			.andExpect(status().isOk());

		assertThat(userRepository.findById(user.getId()).orElseThrow().getTimezone()).isEqualTo("Asia/Seoul");
	}

	@Test
	void notifyAt이_없으면_알림을_끈_상태로_저장한다() throws Exception {
		User user = saveUser();

		complete(user, """
			{"fields":[{"conceptTag":"Spring","level":"INTERMEDIATE"}],"timezone":"Asia/Seoul"}""")
			.andExpect(status().isOk());

		UserNotificationSetting setting = notificationSettingRepository.findByUserId(user.getId()).orElseThrow();
		assertThat(setting.isEnabled()).isFalse();
		assertThat(setting.getNotifyAt()).isNotNull();
	}

	@Test
	void 이미_완료했으면_409다() throws Exception {
		User user = saveUser();
		complete(user, VALID_BODY).andExpect(status().isOk());

		complete(user, VALID_BODY)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ONBOARDING_ALREADY_DONE"));

		// 두 번째 요청이 기존 설정을 중복 저장하지 않는다
		assertThat(userLevelRepository.findByUserId(user.getId())).hasSize(3);
	}

	@Test
	void 분야가_비어_있거나_없으면_400이다() throws Exception {
		User user = saveUser();

		complete(user, """
			{"fields":[],"notifyAt":"09:00","timezone":"Asia/Seoul"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		complete(user, """
			{"notifyAt":"09:00","timezone":"Asia/Seoul"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

		// 검증에 실패한 요청은 온보딩을 완료 처리하지 않는다
		fetchStatus(user).andExpect(jsonPath("$.completed").value(false));
	}

	@Test
	void 지원하지_않는_분야나_중복_분야는_400이다() throws Exception {
		User user = saveUser();

		complete(user, """
			{"fields":[{"conceptTag":"Cobol","level":"BEGINNER"}],"timezone":"Asia/Seoul"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		complete(user, """
			{"fields":[{"conceptTag":"OS","level":"BEGINNER"},{"conceptTag":"OS","level":"INTERMEDIATE"}],"timezone":"Asia/Seoul"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

		assertThat(userLevelRepository.findByUserId(user.getId())).isEmpty();
	}

	@Test
	void 수준이_없거나_올바르지_않으면_400이다() throws Exception {
		User user = saveUser();

		complete(user, """
			{"fields":[{"conceptTag":"OS"}],"timezone":"Asia/Seoul"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		complete(user, """
			{"fields":[{"conceptTag":"OS","level":"EXPERT"}],"timezone":"Asia/Seoul"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
	}

	@Test
	void 올바르지_않은_타임존이나_시각은_400이다() throws Exception {
		User user = saveUser();

		complete(user, """
			{"fields":[{"conceptTag":"OS","level":"BEGINNER"}],"timezone":"Mars/Olympus"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		complete(user, """
			{"fields":[{"conceptTag":"OS","level":"BEGINNER"}],"timezone":"+09:00"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		complete(user, """
			{"fields":[{"conceptTag":"OS","level":"BEGINNER"}],"notifyAt":"25:99","timezone":"Asia/Seoul"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

		fetchStatus(user).andExpect(jsonPath("$.completed").value(false));
	}

	@Test
	void 토큰이_없으면_401이다() throws Exception {
		mockMvc.perform(get("/onboarding/status"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		mockMvc.perform(post("/onboarding/complete").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
	}

	@Test
	void 사용자별로_독립적으로_저장된다() throws Exception {
		User first = saveUser();
		User second = saveUser();

		complete(first, VALID_BODY).andExpect(status().isOk());

		fetchStatus(first).andExpect(jsonPath("$.completed").value(true));
		fetchStatus(second).andExpect(jsonPath("$.completed").value(false));
		assertThat(userLevelRepository.findByUserId(second.getId())).isEmpty();
	}
}
