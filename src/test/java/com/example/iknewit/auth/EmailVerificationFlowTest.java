package com.example.iknewit.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.emailcode.EmailCodePurpose;
import com.example.iknewit.auth.emailcode.EmailCodeRequested;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.user.AccountDeletionPolicy;
import com.example.iknewit.user.AccountPurgeService;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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

// 가입 전 이메일 인증: 인증번호 발송 → 확인(인증 토큰) → 토큰을 실은 가입.
// 인증번호 확인은 오답 횟수를 남기려고 별도 트랜잭션(REQUIRES_NEW)에서 하므로 롤백 테스트로 만들 수 없어 실제로 커밋하고,
// 끝날 때 만든 계정은 완전 삭제 서비스로, 인증번호 행은 직접 지운다. 인증번호 원문은 발행된 이벤트에서 꺼내고
// 실제 메일은 보내지 않는다(JavaMailSender를 가짜로 바꿈)
@SpringBootTest(properties = "auth.rate-limit.ip-max-per-minute=100000")
@AutoConfigureMockMvc
@RecordApplicationEvents
class EmailVerificationFlowTest {

	private static final String PASSWORD = "Password123!";

	@Autowired
	MockMvc mockMvc;
	// AccountCodeFlowTest와 같은 빈 교체(스파이·가짜 메일)를 선언해 스프링 테스트 컨텍스트를 함께 쓴다. 컨텍스트마다
	// DB 연결 풀이 따로 생겨서, 구성이 다른 컨텍스트가 하나 늘면 전체 테스트에서 PostgreSQL 연결 한도(100)를 넘긴다.
	// 스파이는 따로 설정하지 않으면 실제 동작 그대로다
	@MockitoSpyBean
	UserRepository userRepository;
	@Autowired
	AccountPurgeService purgeService;
	@MockitoSpyBean
	AccountDeletionPolicy deletionPolicy;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	ApplicationEvents events;
	@MockitoBean
	JavaMailSender mailSender;

	private final List<String> createdEmails = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		for (String email : createdEmails) {
			for (String userId : jdbcTemplate.queryForList("select id from users where email = ?", String.class,
				email)) {
				jdbcTemplate.update("update users set deleted_at = '2000-01-01T00:00:00Z' where id = ?", userId);
				purgeService.purge(userId, deletionPolicy.cutoff(Instant.now()));
			}
			jdbcTemplate.update("delete from email_codes where email = ?", email);
		}
	}

	private String newEmail() {
		String email = "evf-" + UUID.randomUUID() + "@example.com";
		createdEmails.add(email);
		return email;
	}

	private ResultActions requestCode(String email) throws Exception {
		return mockMvc.perform(post("/auth/verify-email/code").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"" + email + "\"}"));
	}

	private ResultActions verify(String email, String code) throws Exception {
		return mockMvc.perform(post("/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"" + email + "\",\"code\":\"" + code + "\"}"));
	}

	private ResultActions signup(String email, String verificationToken) throws Exception {
		String token = verificationToken == null ? "" : ",\"verificationToken\":\"" + verificationToken + "\"";
		return mockMvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\",\"passwordConfirm\":\"" + PASSWORD
				+ "\",\"nickname\":\"" + TestNicknames.unique("인증가입") + "\"" + token + "}"));
	}

	private String lastCode(String email) {
		List<EmailCodeRequested> sent = events.stream(EmailCodeRequested.class)
			.filter(event -> event.email().equals(email) && event.purpose() == EmailCodePurpose.SIGNUP).toList();
		assertThat(sent).as("발송된 가입 인증번호").isNotEmpty();
		return sent.get(sent.size() - 1).code();
	}

	private String tokenOf(ResultActions verified) throws Exception {
		return JsonPath.read(verified.andReturn().getResponse().getContentAsString(), "$.verificationToken");
	}

	// 서명 가운데 글자를 바꾼다(끝 글자는 base64url 패딩 비트만 바뀌어 같은 서명으로 디코딩될 수 있다)
	private String tamperSignature(String token) {
		int i = token.lastIndexOf('.') + 10;
		char c = token.charAt(i);
		return token.substring(0, i) + (c == 'A' ? 'B' : 'A') + token.substring(i + 1);
	}

	private String wrongCode(String code) {
		return code.equals("000000") ? "111111" : "000000";
	}

	@Test
	void 인증번호를_받아_확인하면_받은_토큰으로_가입된다() throws Exception {
		String email = newEmail();
		requestCode(email).andExpect(status().isNoContent());

		ResultActions verified = verify(email, lastCode(email))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.expiresInSeconds").value(1800));

		signup(email, tokenOf(verified))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.user.email").value(email));
		assertThat(userRepository.existsByEmailAndDeletedAtIsNull(email)).isTrue();
	}

	@Test
	void 대소문자가_달라도_정규화한_같은_이메일이면_가입된다() throws Exception {
		String email = newEmail();
		requestCode(email.toUpperCase()).andExpect(status().isNoContent());
		String token = tokenOf(verify(email.toUpperCase(), lastCode(email)).andExpect(status().isOk()));

		signup(email, token).andExpect(status().isCreated());
	}

	@Test
	void 인증_토큰이_없으면_가입할_수_없다() throws Exception {
		String email = newEmail();

		signup(email, null)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_VERIFICATION_REQUIRED"));
		assertThat(userRepository.existsByEmailAndDeletedAtIsNull(email)).isFalse();
	}

	@Test
	void 다른_이메일을_인증한_토큰으로는_가입할_수_없다() throws Exception {
		String verifiedEmail = newEmail();
		String otherEmail = newEmail();
		requestCode(verifiedEmail).andExpect(status().isNoContent());
		String token = tokenOf(verify(verifiedEmail, lastCode(verifiedEmail)).andExpect(status().isOk()));

		signup(otherEmail, token)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_VERIFICATION_REQUIRED"));
		assertThat(userRepository.existsByEmailAndDeletedAtIsNull(otherEmail)).isFalse();
	}

	@Test
	void 만료되거나_위조되거나_다른_용도의_토큰은_가입에_쓸_수_없다() throws Exception {
		String email = newEmail();
		User someone = userRepository.saveAndFlush(User.builder().email(newEmail()).passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("토큰용도")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());

		List<String> invalidTokens = List.of(
			jwtProvider.createEmailVerificationToken(email, Duration.ofSeconds(-1)), // 만료
			tamperSignature(jwtProvider.createEmailVerificationToken(email, Duration.ofMinutes(30))), // 서명 위조
			jwtProvider.createAccessToken(someone.getId()), // 로그인 토큰
			"not-a-jwt",
			"a".repeat(SignupVerificationService.MAX_TOKEN_LENGTH + 1)); // 길이 초과도 VALIDATION_ERROR가 아니라 같은 400
		for (String token : invalidTokens) {
			signup(email, token)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("EMAIL_VERIFICATION_REQUIRED"));
		}
		assertThat(userRepository.existsByEmailAndDeletedAtIsNull(email)).isFalse();
	}

	@Test
	void 인증_토큰은_로그인_토큰으로_쓸_수_없다() throws Exception {
		String token = jwtProvider.createEmailVerificationToken(newEmail(), Duration.ofMinutes(30));

		mockMvc.perform(post("/users/me/deletion-code").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
	}

	@Test
	void 틀린_인증번호는_거절하고_다섯_번_틀리면_맞는_번호도_쓸_수_없다() throws Exception {
		String email = newEmail();
		requestCode(email).andExpect(status().isNoContent());
		String code = lastCode(email);

		for (int i = 0; i < 5; i++) {
			verify(email, wrongCode(code))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("EMAIL_CODE_INVALID"));
		}
		verify(email, code)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_CODE_INVALID"));
	}

	@Test
	void 인증번호는_한_번만_쓸_수_있다() throws Exception {
		String email = newEmail();
		requestCode(email).andExpect(status().isNoContent());
		String code = lastCode(email);

		verify(email, code).andExpect(status().isOk());
		verify(email, code)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("EMAIL_CODE_INVALID"));
	}

	@Test
	void 이미_가입된_이메일은_인증번호를_보내지_않고_409를_준다() throws Exception {
		String email = newEmail();
		userRepository.saveAndFlush(User.builder().email(email).passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("가입됨")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());

		requestCode(email.toUpperCase())
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("EMAIL_ALREADY_EXISTS"));
		assertThat(events.stream(EmailCodeRequested.class).filter(event -> event.email().equals(email))).isEmpty();
	}

	@Test
	void 탈퇴_유예_중인_이메일은_인증번호_대신_복구를_안내한다() throws Exception {
		String email = newEmail();
		User user = userRepository.saveAndFlush(User.builder().email(email).passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("유예중")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());

		requestCode(email)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ACCOUNT_PENDING_DELETION"));
		assertThat(events.stream(EmailCodeRequested.class).filter(event -> event.email().equals(email))).isEmpty();
	}

	@Test
	void 인증번호는_60초_안에_다시_받을_수_없다() throws Exception {
		String email = newEmail();
		requestCode(email).andExpect(status().isNoContent());

		requestCode(email)
			.andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.error.code").value("TOO_MANY_REQUESTS"))
			.andExpect(header().exists(HttpHeaders.RETRY_AFTER));
	}

	@Test
	void 이메일_형식이_틀리면_400이다() throws Exception {
		requestCode("not-an-email")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
	}
}
