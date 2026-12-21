package com.example.iknewit.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.emailcode.EmailCodePurpose;
import com.example.iknewit.auth.emailcode.EmailCodeRequested;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.auth.social.OAuth2UserInfoFactory;
import com.example.iknewit.auth.social.SocialAuthService;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 메일 인증번호가 필요한 흐름(비밀번호 없는 구글 계정의 탈퇴·복구)과 인증번호 규칙(오답 횟수, 재발송 간격, 시간당 횟수).
// 인증번호 확인은 오답 횟수를 남기려고 별도 트랜잭션(REQUIRES_NEW)에서 하므로, 발급한 코드가 커밋되어 있어야 한다.
// 그래서 롤백 테스트가 아니라 실제로 커밋하고, 만든 계정은 끝날 때 완전 삭제 서비스로 지운다.
// 인증번호 원문은 발행된 이벤트에서 꺼내고, 실제 메일은 보내지 않는다(JavaMailSender를 가짜로 바꿈)
@SpringBootTest(properties = "auth.rate-limit.ip-max-per-minute=100000")
@AutoConfigureMockMvc
@RecordApplicationEvents
class AccountCodeFlowTest {

	@Autowired
	MockMvc mockMvc;
	// 동시 복구 테스트에서 두 요청이 유예 계정을 다 읽은 뒤에 잠금을 겨루게 하려고 감싼다(평소에는 실제 동작 그대로)
	@MockitoSpyBean
	UserRepository userRepository;
	@Autowired
	AccountPurgeService purgeService;
	// 잠금 뒤의 유예 만료 재확인을 검증하려고 감싼다(평소에는 실제 동작 그대로)
	@MockitoSpyBean
	AccountDeletionPolicy deletionPolicy;
	@Autowired
	SocialAuthService socialAuthService;
	@Autowired
	AccountPurgeScheduler purgeScheduler;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	ApplicationEvents events;
	@Autowired
	org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
	@MockitoBean
	JavaMailSender mailSender;

	private final List<String> createdUserIds = new ArrayList<>();
	private final List<String> createdEmails = new ArrayList<>();

	// 완전 삭제는 메일 인증번호를 지우지 않으므로(이메일만으로 묶여 있어 같은 이메일의 새 계정 코드를 지울 수 있음) 따로 지운다
	@AfterEach
	void cleanUp() {
		for (String userId : createdUserIds) {
			jdbcTemplate.update("update users set deleted_at = '2000-01-01T00:00:00Z' where id = ?", userId);
			purgeService.purge(userId, deletionPolicy.cutoff(Instant.now()));
		}
		for (String email : createdEmails) {
			jdbcTemplate.update("delete from email_codes where email = ?", email);
		}
	}

	private User googleUser() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("acf-" + UUID.randomUUID() + "@gmail.com").nickname(TestNicknames.unique("구글탈퇴"))
			.provider(AuthProvider.GOOGLE).providerId("sub-" + UUID.randomUUID()).timezone("Asia/Seoul").build());
		createdUserIds.add(user.getId());
		createdEmails.add(user.getEmail());
		return user;
	}

	private User emailUser() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("acf-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("메일탈퇴")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		createdUserIds.add(user.getId());
		createdEmails.add(user.getEmail());
		return user;
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions requestDeletionCode(User user) throws Exception {
		return mockMvc.perform(post("/users/me/deletion-code").header(HttpHeaders.AUTHORIZATION, bearer(user)));
	}

	private ResultActions deleteWithCode(User user, String code) throws Exception {
		return mockMvc.perform(delete("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}"));
	}

	private ResultActions requestRestoreCode(String email) throws Exception {
		return mockMvc.perform(post("/auth/account/restore/code").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"" + email + "\"}"));
	}

	private ResultActions restoreWithCode(String email, String code) throws Exception {
		return mockMvc.perform(post("/auth/account/restore").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"" + email + "\",\"code\":\"" + code + "\"}"));
	}

	// 이 이메일·목적으로 발행된 마지막 인증번호
	private String lastCode(String email, EmailCodePurpose purpose) {
		List<EmailCodeRequested> sent = events.stream(EmailCodeRequested.class)
			.filter(event -> event.email().equals(email) && event.purpose() == purpose).toList();
		assertThat(sent).as("발송된 인증번호").isNotEmpty();
		return sent.get(sent.size() - 1).code();
	}

	private long sentCount(String email) {
		return events.stream(EmailCodeRequested.class).filter(event -> event.email().equals(email)).count();
	}

	private static String wrong(String code) {
		return code.equals("000000") ? "111111" : "000000";
	}

	// 재발송 간격(60초)이 지난 것처럼 마지막 발송 시각을 과거로 옮긴다
	private void allowResend(String email) {
		jdbcTemplate.update("update email_codes set last_sent_at = last_sent_at - interval '61 seconds' where email = ?",
			email);
	}

	private boolean isDeleted(User user) {
		return jdbcTemplate.queryForObject("select deleted_at from users where id = ?", Timestamp.class,
			user.getId()) != null;
	}

	private void deleteGoogleUser(User user) throws Exception {
		requestDeletionCode(user).andExpect(status().isNoContent());
		deleteWithCode(user, lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE)).andExpect(status().isNoContent());
	}

	// ---------- 구글 계정 탈퇴 ----------

	@Test
	void 구글_계정은_메일_인증번호로_탈퇴한다() throws Exception {
		User user = googleUser();

		requestDeletionCode(user).andExpect(status().isNoContent());
		String code = lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE);
		assertThat(code).matches("\\d{6}");

		deleteWithCode(user, wrong(code))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_CODE_INVALID"));
		assertThat(isDeleted(user)).isFalse();

		deleteWithCode(user, code)
			.andExpect(status().isNoContent())
			.andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));
		assertThat(isDeleted(user)).isTrue();
		// 남은 인증번호는 모두 쓸 수 없다. 행은 발송 제한 이력 때문에 남긴다
		assertThat(jdbcTemplate.queryForObject("select count(*) from email_codes where email = ? and expires_at > now()",
			Integer.class, user.getEmail())).isZero();
	}

	@Test
	void 탈퇴하고_복구해도_인증번호_발송_제한은_이어진다() throws Exception {
		User user = googleUser();
		deleteGoogleUser(user);
		requestRestoreCode(user.getEmail()).andExpect(status().isNoContent());
		restoreWithCode(user.getEmail(), lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_RESTORE))
			.andExpect(status().isOk());

		// 방금(60초 안에) 탈퇴 인증번호를 받았으므로, 탈퇴·복구를 거쳐도 바로 다시 받을 수 없다
		requestDeletionCode(user)
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists(HttpHeaders.RETRY_AFTER));
	}

	@Test
	void 구글_계정이_인증번호_없이_탈퇴하면_400이다() throws Exception {
		User user = googleUser();

		mockMvc.perform(delete("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user))
				.contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"Password1!\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		mockMvc.perform(delete("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user))
				.contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"12ab56\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		// 받은 적 없는 인증번호
		deleteWithCode(user, "123456")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_CODE_INVALID"));
		assertThat(isDeleted(user)).isFalse();
	}

	// ---------- 인증번호 규칙 ----------

	@Test
	void 인증번호를_5번_틀리면_맞는_번호도_쓸_수_없고_새로_받으면_다시_된다() throws Exception {
		User user = googleUser();
		requestDeletionCode(user).andExpect(status().isNoContent());
		String code = lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE);

		for (int i = 0; i < 5; i++) {
			deleteWithCode(user, wrong(code)).andExpect(status().isBadRequest());
		}
		deleteWithCode(user, code)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_CODE_INVALID"));
		assertThat(isDeleted(user)).isFalse();

		allowResend(user.getEmail());
		requestDeletionCode(user).andExpect(status().isNoContent());
		String fresh = lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE);
		deleteWithCode(user, fresh).andExpect(status().isNoContent());
		assertThat(isDeleted(user)).isTrue();
	}

	@Test
	void 새로_받으면_이전_인증번호는_쓸_수_없다() throws Exception {
		User user = googleUser();
		requestDeletionCode(user).andExpect(status().isNoContent());
		String first = lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE);
		allowResend(user.getEmail());
		requestDeletionCode(user).andExpect(status().isNoContent());
		String second = lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE);

		if (!first.equals(second)) {
			deleteWithCode(user, first).andExpect(status().isBadRequest());
		}
		deleteWithCode(user, second).andExpect(status().isNoContent());
	}

	@Test
	void 만료된_인증번호는_쓸_수_없다() throws Exception {
		User user = googleUser();
		requestDeletionCode(user).andExpect(status().isNoContent());
		String code = lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE);
		jdbcTemplate.update("update email_codes set expires_at = now() - interval '1 second' where email = ?",
			user.getEmail());

		deleteWithCode(user, code)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_CODE_INVALID"));
	}

	@Test
	void 인증번호는_60초_안에_다시_받을_수_없고_시간당_5번까지다() throws Exception {
		User user = googleUser();
		requestDeletionCode(user).andExpect(status().isNoContent());

		requestDeletionCode(user)
			.andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.error.code").value("TOO_MANY_REQUESTS"))
			.andExpect(header().exists(HttpHeaders.RETRY_AFTER));

		for (int i = 0; i < 4; i++) {
			allowResend(user.getEmail());
			requestDeletionCode(user).andExpect(status().isNoContent());
		}
		allowResend(user.getEmail());
		requestDeletionCode(user)
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists(HttpHeaders.RETRY_AFTER));
		assertThat(sentCount(user.getEmail())).isEqualTo(5);
	}

	// ---------- 구글 계정 복구 ----------

	@Test
	void 유예_중인_구글_계정은_메일_인증번호로_복구하고_바로_로그인된다() throws Exception {
		User user = googleUser();
		deleteGoogleUser(user);

		requestRestoreCode(user.getEmail()).andExpect(status().isNoContent());
		String code = lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_RESTORE);

		restoreWithCode(user.getEmail(), wrong(code))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_CODE_INVALID"));
		restoreWithCode(user.getEmail(), code)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accessToken").isNotEmpty())
			.andExpect(jsonPath("$.user.id").value(user.getId()));
		assertThat(isDeleted(user)).isFalse();

		// 한 번 쓴 인증번호는 다시 쓸 수 없다
		restoreWithCode(user.getEmail(), code).andExpect(status().isBadRequest());
	}

	@Test
	void 유예_중인_구글_계정으로_구글_로그인하면_복구를_안내한다() throws Exception {
		User user = googleUser();
		deleteGoogleUser(user);
		Map<String, Object> attributes = new HashMap<>();
		attributes.put("sub", user.getProviderId());
		attributes.put("email", user.getEmail());
		attributes.put("email_verified", true);
		attributes.put("name", "홍길동");

		assertThatThrownBy(() -> socialAuthService.loginOrSignup(OAuth2UserInfoFactory.create("google", attributes)))
			.isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_PENDING_DELETION));
		// 새 계정을 만들지 않았다
		assertThat(jdbcTemplate.queryForObject("select count(*) from users where email = ?", Integer.class,
			user.getEmail())).isOne();
	}

	@Test
	void 복구_인증번호는_유예_중인_비밀번호_없는_계정에만_보내고_응답은_항상_같다() throws Exception {
		User active = googleUser();
		User pendingEmailAccount = emailUser();
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", pendingEmailAccount.getId());
		String unknown = "nobody-" + UUID.randomUUID() + "@gmail.com";

		requestRestoreCode(unknown).andExpect(status().isNoContent());
		requestRestoreCode(active.getEmail()).andExpect(status().isNoContent());
		requestRestoreCode(pendingEmailAccount.getEmail()).andExpect(status().isNoContent());

		assertThat(sentCount(unknown)).isZero();
		assertThat(sentCount(active.getEmail())).isZero();
		assertThat(sentCount(pendingEmailAccount.getEmail())).isZero();
		// 인증번호를 받지 않았으니 인증번호로 복구할 수도 없다
		restoreWithCode(pendingEmailAccount.getEmail(), "123456").andExpect(status().isBadRequest());
	}

	@Test
	void 탈퇴_인증번호로는_복구할_수_없다() throws Exception {
		User user = googleUser();
		requestDeletionCode(user).andExpect(status().isNoContent());
		String deleteCode = lastCode(user.getEmail(), EmailCodePurpose.ACCOUNT_DELETE);
		// 같은 번호를 다시 쓰지 않도록 탈퇴는 관리자처럼 직접 처리한다(인증번호는 남긴다)
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());

		restoreWithCode(user.getEmail(), deleteCode)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_CODE_INVALID"));
		assertThat(isDeleted(user)).isTrue();
	}

	// ---------- 만료된 인증번호 정리 ----------

	@Test
	void 예약_실행처럼_트랜잭션_없이_불러도_쓸모없어진_인증번호_행을_지운다() throws Exception {
		User user = googleUser();
		requestDeletionCode(user).andExpect(status().isNoContent());
		// 코드가 만료되고 발송 윈도우도 하루 넘게 지난 행으로 만든다
		jdbcTemplate.update("update email_codes set expires_at = now() - interval '2 days', "
			+ "window_started_at = now() - interval '2 days', last_sent_at = now() - interval '2 days' where email = ?",
			user.getEmail());

		// 스케줄러의 scheduled()는 같은 객체의 메서드를 직접 부르므로 @Transactional 프록시를 거치지 않는다.
		// 그래서 저장소 메서드가 스스로 트랜잭션을 열어야 한다(테스트도 트랜잭션 밖에서 부른다)
		purgeScheduler.cleanUpEmailCodes(Instant.now());

		assertThat(jdbcTemplate.queryForObject("select count(*) from email_codes where email = ?", Integer.class,
			user.getEmail())).isZero();
	}

	// ---------- 동시 복구 ----------

	@Test
	void 비밀번호로_동시에_두_번_복구해도_둘_다_로그인되고_계정은_한_번만_복구된다() throws Exception {
		String password = "Password1!";
		User user = userRepository.saveAndFlush(User.builder()
			.email("acf-" + UUID.randomUUID() + "@example.com").passwordHash(passwordEncoder.encode(password))
			.nickname(TestNicknames.unique("동시복구")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		createdUserIds.add(user.getId());
		createdEmails.add(user.getEmail());
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
		String body = "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), password);

		// 두 요청이 모두 같은 유예 상태를 읽은 뒤에 사용자 행 잠금을 겨루게 한다. 시작만 맞추면 한쪽이 조회 전에
		// 늦어질 때 먼저 끝난 복구를 보고 유예 계정이 없다며 401이 되어 의도한 경로(잠금 경쟁)를 검증하지 못한다
		java.util.concurrent.CyclicBarrier bothRead = new java.util.concurrent.CyclicBarrier(2);
		// 저장소는 인터페이스 프록시라 callRealMethod를 쓸 수 없어 스파이의 기본 동작(실제 빈에 위임)으로 부른다
		org.mockito.stubbing.Answer<?> real = org.mockito.Mockito.mockingDetails(userRepository)
			.getMockCreationSettings().getDefaultAnswer();
		org.mockito.Mockito.doAnswer(invocation -> {
			Object result = real.answer(invocation);
			bothRead.await(10, java.util.concurrent.TimeUnit.SECONDS);
			return result;
		}).when(userRepository).findPendingAccounts(org.mockito.ArgumentMatchers.anyString(),
			org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

		java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
		java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
		try {
			List<java.util.concurrent.Future<Integer>> results = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				results.add(pool.submit(() -> {
					start.await();
					return mockMvc.perform(post("/auth/account/restore").contentType(MediaType.APPLICATION_JSON)
						.content(body)).andReturn().getResponse().getStatus();
				}));
			}
			start.countDown();
			for (java.util.concurrent.Future<Integer> result : results) {
				// 먼저 잠근 요청이 복구하고, 다른 요청은 복구된 계정을 최신 해시로 다시 확인한 뒤 로그인한다
				assertThat(result.get(30, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(200);
			}
		} finally {
			pool.shutdownNow();
		}
		assertThat(isDeleted(user)).isFalse();
		// 단일 디바이스 로그인이라 Refresh Token은 마지막 세션 하나만 남는다
		assertThat(jdbcTemplate.queryForObject("select count(*) from refresh_tokens where user_id = ?", Integer.class,
			user.getId())).isOne();
	}

	@Test
	void 잠금을_기다리는_사이_유예가_끝나면_복구하지_않는다() throws Exception {
		String password = "Password1!";
		User user = userRepository.saveAndFlush(User.builder()
			.email("acf-" + UUID.randomUUID() + "@example.com").passwordHash(passwordEncoder.encode(password))
			.nickname(TestNicknames.unique("마감복구")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		createdUserIds.add(user.getId());
		createdEmails.add(user.getEmail());
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());

		// 요청 시작 때의 cutoff로는 유예 중이지만, 잠금을 얻은 뒤의 cutoff로는 마감이 지난 상황을 만든다
		java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
		org.mockito.Mockito.doAnswer(invocation -> calls.getAndIncrement() == 0
				? invocation.callRealMethod()
				: Instant.now().plus(java.time.Duration.ofDays(1)))
			.when(deletionPolicy).cutoff(org.mockito.ArgumentMatchers.any());

		mockMvc.perform(post("/auth/account/restore").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), password)))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));

		org.mockito.Mockito.reset(deletionPolicy);
		assertThat(isDeleted(user)).isTrue();
		assertThat(jdbcTemplate.queryForObject("select count(*) from refresh_tokens where user_id = ?", Integer.class,
			user.getId())).isZero();
	}
}
