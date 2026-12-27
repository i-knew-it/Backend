package com.example.iknewit.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

class ProductionSettingsCheckTest {

	private final ProductionSettingsCheck check = new ProductionSettingsCheck();

	private static MockEnvironment complete() {
		MockEnvironment env = new MockEnvironment();
		ProductionSettingsCheck.REQUIRED.forEach(name -> env.setProperty(name, "secret-value"));
		env.setProperty("FRONTEND_URL", "https://anunjul.vercel.app");
		env.setProperty("GOOGLE_REDIRECT_URI", "https://anunjul.vercel.app/api/auth/oauth2/callback/google");
		env.setProperty("KAKAO_REDIRECT_URI", "https://anunjul.vercel.app/api/auth/oauth2/callback/kakao");
		env.setActiveProfiles("prod");
		return env;
	}

	@Test
	void 운영에서_필요한_값이_모두_있으면_통과한다() {
		assertThatCode(() -> check.postProcessEnvironment(complete(), new SpringApplication())).doesNotThrowAnyException();
	}

	@Test
	void 빠진_값을_한_번에_모두_알려주고_다른_값은_메시지에_넣지_않는다() {
		MockEnvironment env = complete();
		env.setProperty("MAIL_HOST", " ");
		env.setProperty("STORAGE_BUCKET", "");
		assertThatThrownBy(() -> check.postProcessEnvironment(env, new SpringApplication()))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("MAIL_HOST").hasMessageContaining("STORAGE_BUCKET")
			.hasMessageNotContaining("DB_PASSWORD").hasMessageNotContaining("secret-value");
	}

	@Test
	void 로컬용_주소나_꺼진_채팅_한도는_거절한다() {
		MockEnvironment env = complete();
		env.setProperty("FRONTEND_URL", "http://localhost:3000");
		env.setProperty("chat.free.daily-limit", "0");
		assertThat(ProductionSettingsCheck.findProblems(env)).hasSize(2)
			.anyMatch(p -> p.startsWith("FRONTEND_URL")).anyMatch(p -> p.startsWith("CHAT_FREE_DAILY_LIMIT"));
		env.setProperty("chat.free.daily-limit", "-1");
		assertThat(ProductionSettingsCheck.findProblems(env)).hasSize(2);
		env.setProperty("chat.free.daily-limit", "30");
		assertThat(ProductionSettingsCheck.findProblems(env)).hasSize(1);
	}

	@Test
	void 원격_DB에서는_인증서_확인을_끌_수_없다() {
		MockEnvironment env = complete();
		env.setProperty("DB_HOST", "iknewit.abc.ap-northeast-2.rds.amazonaws.com");
		env.setProperty("DB_SSL_MODE", "verify-full");
		assertThat(ProductionSettingsCheck.findProblems(env)).isEmpty();
		for (String mode : new String[] {"disable", "require"}) {
			env.setProperty("DB_SSL_MODE", mode);
			assertThat(ProductionSettingsCheck.findProblems(env)).singleElement().asString().startsWith("DB_SSL_MODE");
		}
		env.setProperty("DB_HOST", "postgres");
		assertThat(ProductionSettingsCheck.findProblems(env)).isEmpty();
	}

	@Test
	void 운영이_아니면_확인하지_않는다() {
		assertThatCode(() -> check.postProcessEnvironment(new MockEnvironment(), new SpringApplication()))
			.doesNotThrowAnyException();
	}
}
