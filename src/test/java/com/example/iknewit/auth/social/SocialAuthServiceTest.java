package com.example.iknewit.auth.social;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.iknewit.auth.AuthResult;
import com.example.iknewit.auth.AuthService;
import com.example.iknewit.auth.dto.LoginRequest;
import com.example.iknewit.auth.emailcode.EmailCodePurpose;
import com.example.iknewit.auth.emailcode.EmailCodeService;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

// 실제 Google 호출 없이, Google이 돌려준 사용자 정보(가짜)로 가입/로그인 규칙을 검증한다
@SpringBootTest
@Transactional
class SocialAuthServiceTest {

	@Autowired
	SocialAuthService socialAuthService;
	@Autowired
	AuthService authService;
	@Autowired
	UserRepository userRepository;
	@Autowired
	EmailCodeService emailCodeService;
	@PersistenceContext
	EntityManager em;

	private Map<String, Object> google(String sub, String email, Object verified, String name) {
		Map<String, Object> attributes = new HashMap<>();
		attributes.put("sub", sub);
		attributes.put("email", email);
		attributes.put("email_verified", verified);
		attributes.put("name", name);
		return attributes;
	}

	private OAuth2UserInfo info(Map<String, Object> attributes) {
		return OAuth2UserInfoFactory.create("google", attributes);
	}

	private String uniqueEmail() {
		return "social-" + UUID.randomUUID() + "@gmail.com";
	}

	private long refreshTokenRowsOf(String userId) {
		return (Long) em.createQuery("select count(r) from RefreshToken r where r.userId = :userId")
			.setParameter("userId", userId).getSingleResult();
	}

	@Test
	void 처음_로그인하면_Google_계정으로_가입된다() {
		String email = uniqueEmail();
		String sub = "g-" + UUID.randomUUID();

		AuthResult result = socialAuthService.loginOrSignup(info(google(sub, email, true, "홍 길동!")));

		User user = userRepository.findById(result.user().id()).orElseThrow();
		assertThat(user.getProvider()).isEqualTo(AuthProvider.GOOGLE);
		assertThat(user.getProviderId()).isEqualTo(sub);
		assertThat(user.getEmail()).isEqualTo(email);
		assertThat(user.getNickname()).isEqualTo("홍길동"); // 닉네임 규칙에 맞게 정리
		assertThat(user.getPasswordHash()).isNull();
		assertThat(user.isOnboardingCompleted()).isFalse();
		assertThat(result.accessToken()).isNotBlank();
		assertThat(result.refreshToken()).isNotBlank();
	}

	@Test
	void 표시_이름이_이미_쓰는_닉네임이면_숫자를_붙여_고유하게_가입된다() {
		// 다른 테스트의 데이터와 겹치지 않도록 이 테스트만의 이름을 쓴다(영문 8자 + 숫자)
		String base = "Dup" + UUID.randomUUID().toString().replaceAll("[^0-9a-f]", "").substring(0, 8);
		userRepository.saveAndFlush(User.builder().email(uniqueEmail()).passwordHash("{bcrypt}x").nickname(base)
			.provider(AuthProvider.EMAIL).build());

		// 대소문자만 달라도 같은 닉네임으로 본다
		AuthResult result = socialAuthService.loginOrSignup(
			info(google("g-" + UUID.randomUUID(), uniqueEmail(), true, base.toUpperCase())));

		String nickname = userRepository.findById(result.user().id()).orElseThrow().getNickname();
		assertThat(nickname).isNotEqualToIgnoringCase(base);
		assertThat(nickname).startsWith(base.toUpperCase()).hasSize(base.length() + 4);
		assertThat(nickname).matches(com.example.iknewit.user.Nickname.REGEX);
	}

	@Test
	void 표시_이름이_20자여도_숫자를_붙인_닉네임은_20자를_넘지_않는다() {
		String base = "A" + UUID.randomUUID().toString().replaceAll("[^0-9a-f]", "").substring(0, 19);
		userRepository.saveAndFlush(User.builder().email(uniqueEmail()).passwordHash("{bcrypt}x").nickname(base)
			.provider(AuthProvider.EMAIL).build());

		AuthResult result = socialAuthService.loginOrSignup(
			info(google("g-" + UUID.randomUUID(), uniqueEmail(), true, base)));

		String nickname = userRepository.findById(result.user().id()).orElseThrow().getNickname();
		assertThat(nickname).hasSize(20).isNotEqualToIgnoringCase(base).startsWith(base.substring(0, 16));
		assertThat(nickname).matches(com.example.iknewit.user.Nickname.REGEX);
	}

	@Test
	void Google_이메일은_소문자로_정규화해_저장한다() {
		String sub = "g-" + UUID.randomUUID();
		String email = uniqueEmail();

		AuthResult result = socialAuthService.loginOrSignup(info(google(sub, email.toUpperCase(), true, "tester")));

		assertThat(result.user().email()).isEqualTo(email);
	}

	@Test
	void 다시_로그인하면_같은_계정으로_들어가고_새로_가입되지_않는다() {
		String sub = "g-" + UUID.randomUUID();
		String email = uniqueEmail();
		AuthResult first = socialAuthService.loginOrSignup(info(google(sub, email, true, "tester")));
		long usersBefore = userRepository.count();

		AuthResult second = socialAuthService.loginOrSignup(info(google(sub, email, true, "tester")));

		assertThat(second.user().id()).isEqualTo(first.user().id());
		assertThat(userRepository.count()).isEqualTo(usersBefore);
		// 단일 디바이스: 새 로그인 때 이전 토큰이 정리되어 1개만 남는다
		assertThat(refreshTokenRowsOf(first.user().id())).isEqualTo(1);
	}

	@Test
	void 새로_로그인하면_이전_로그인의_리프레시_토큰은_무효가_된다() {
		String sub = "g-" + UUID.randomUUID();
		String email = uniqueEmail();
		AuthResult first = socialAuthService.loginOrSignup(info(google(sub, email, true, "tester")));
		socialAuthService.loginOrSignup(info(google(sub, email, true, "tester")));

		assertThatThrownBy(() -> authService.refresh(first.refreshToken()))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOKEN_INVALID));
	}

	@Test
	void 제공자_쪽에서_이메일을_바꾸면_다음_로그인_때_계정_이메일도_바뀐다() {
		String sub = "g-" + UUID.randomUUID();
		String newEmail = uniqueEmail();
		AuthResult first = socialAuthService.loginOrSignup(info(google(sub, uniqueEmail(), true, "tester")));

		AuthResult second = socialAuthService.loginOrSignup(info(google(sub, newEmail.toUpperCase(), true, "tester")));

		assertThat(second.user().id()).isEqualTo(first.user().id());
		assertThat(second.user().email()).isEqualTo(newEmail);
		em.clear();
		assertThat(userRepository.findById(first.user().id()).orElseThrow().getEmail()).isEqualTo(newEmail);
	}

	@Test
	void 이메일을_맞출_때_그사이_바뀐_닉네임과_온보딩_상태를_되돌리지_않는다() {
		String sub = "g-" + UUID.randomUUID();
		String newEmail = uniqueEmail();
		String userId = socialAuthService.loginOrSignup(info(google(sub, uniqueEmail(), true, "tester"))).user().id();
		// 로그인이 사용자를 읽은 뒤에 다른 요청이 프로필을 바꾼 상황: 엔티티는 옛 값으로 남기고 DB만 바꾼다
		User stale = userRepository.findById(userId).orElseThrow();
		String newNickname = TestNicknames.unique("바꾼이름");
		em.createNativeQuery("update users set nickname = :nickname, onboarding_completed = true where id = :id")
			.setParameter("nickname", newNickname).setParameter("id", userId).executeUpdate();
		assertThat(stale.getNickname()).isNotEqualTo(newNickname);

		socialAuthService.loginOrSignup(info(google(sub, newEmail, true, "tester")));

		em.flush();
		em.clear();
		User saved = userRepository.findById(userId).orElseThrow();
		assertThat(saved.getEmail()).isEqualTo(newEmail);
		assertThat(saved.getNickname()).isEqualTo(newNickname);
		assertThat(saved.isOnboardingCompleted()).isTrue();
	}

	@Test
	void 이메일이_바뀌면_옛_이메일로_보낸_인증번호는_무효가_된다() {
		String sub = "g-" + UUID.randomUUID();
		String oldEmail = uniqueEmail();
		socialAuthService.loginOrSignup(info(google(sub, oldEmail, true, "tester")));
		emailCodeService.issue(oldEmail, EmailCodePurpose.ACCOUNT_DELETE);
		em.flush();
		assertThat(usableCodesOf(oldEmail)).isEqualTo(1);

		socialAuthService.loginOrSignup(info(google(sub, uniqueEmail(), true, "tester")));

		assertThat(usableCodesOf(oldEmail)).isZero();
	}

	private long usableCodesOf(String email) {
		return (Long) em.createQuery("select count(c) from EmailCode c where c.email = :email and c.expiresAt > :now")
			.setParameter("email", email).setParameter("now", java.time.Instant.now()).getSingleResult();
	}

	@Test
	void 바뀐_이메일을_다른_활성_계정이_쓰고_있으면_이메일은_그대로_두고_로그인한다() {
		String sub = "g-" + UUID.randomUUID();
		String oldEmail = uniqueEmail();
		String takenEmail = uniqueEmail();
		AuthResult first = socialAuthService.loginOrSignup(info(google(sub, oldEmail, true, "tester")));
		socialAuthService.loginOrSignup(info(google("g-" + UUID.randomUUID(), takenEmail, true, "other")));

		AuthResult second = socialAuthService.loginOrSignup(info(google(sub, takenEmail, true, "tester")));

		assertThat(second.user().id()).isEqualTo(first.user().id());
		assertThat(second.user().email()).isEqualTo(oldEmail);
	}

	@Test
	void 바뀐_이메일이_탈퇴_유예_중인_계정의_것이면_가져가지_않는다() {
		String sub = "g-" + UUID.randomUUID();
		String oldEmail = uniqueEmail();
		String pendingEmail = uniqueEmail();
		socialAuthService.loginOrSignup(info(google(sub, oldEmail, true, "tester")));
		AuthResult leaving = socialAuthService.loginOrSignup(
			info(google("g-" + UUID.randomUUID(), pendingEmail, true, "other")));
		User pending = userRepository.findById(leaving.user().id()).orElseThrow();
		pending.softDelete();
		userRepository.saveAndFlush(pending);

		AuthResult second = socialAuthService.loginOrSignup(info(google(sub, pendingEmail, true, "tester")));

		assertThat(second.user().email()).isEqualTo(oldEmail);
	}

	@Test
	void 같은_이메일의_일반_계정이_있으면_자동_연동하지_않고_거절한다() {
		String email = uniqueEmail();
		userRepository.saveAndFlush(User.builder().email(email).passwordHash("{bcrypt}x").nickname(TestNicknames.unique("기존회원"))
			.provider(AuthProvider.EMAIL).build());
		long usersBefore = userRepository.count();

		assertThatThrownBy(() -> socialAuthService.loginOrSignup(
			info(google("g-" + UUID.randomUUID(), email, true, "tester"))))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS));
		assertThat(userRepository.count()).isEqualTo(usersBefore);
	}

	@Test
	void 이메일이_인증되지_않은_Google_계정은_거절한다() {
		assertThatThrownBy(() -> socialAuthService.loginOrSignup(
			info(google("g-" + UUID.randomUUID(), uniqueEmail(), false, "tester"))))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED));

		// email_verified 값이 아예 없는 경우도 인증되지 않은 것으로 본다
		assertThatThrownBy(() -> socialAuthService.loginOrSignup(
			info(google("g-" + UUID.randomUUID(), uniqueEmail(), null, "tester"))))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED));
	}

	@Test
	void 이메일이나_사용자_ID가_없으면_거절한다() {
		assertThatThrownBy(() -> socialAuthService.loginOrSignup(info(google("g-1", null, true, "tester"))))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED));
		assertThatThrownBy(() -> socialAuthService.loginOrSignup(info(google(null, uniqueEmail(), true, "tester"))))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.OAUTH_FAILED));
	}

	@Test
	void 소셜로_가입한_계정은_이메일_비밀번호로_로그인할_수_없다() {
		String email = uniqueEmail();
		socialAuthService.loginOrSignup(info(google("g-" + UUID.randomUUID(), email, true, "tester")));

		assertThatThrownBy(() -> authService.login(new LoginRequest(email, "Password123!"), "10.2.0.1"))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
	}
}
