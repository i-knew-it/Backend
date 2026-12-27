package com.example.iknewit.common.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.util.StringUtils;

/**
 * 운영(prod) 프로필에서 꼭 필요한 환경변수가 빠졌거나 로컬용 값이면 기동을 멈춘다.
 * 로컬 편의를 위한 기본값(메일은 localhost:1025, 이미지 저장소는 꺼짐 등) 때문에, 확인하지 않으면 운영에서도 켜지기는 하고
 * 인증번호 메일이나 로그인 유지가 조용히 동작하지 않는다. DB 연결과 마이그레이션보다 먼저 확인하고,
 * 하나씩 고치며 재시작하지 않게 문제를 한 번에 모두 알려 준다. 값은 메시지에 넣지 않는다(비밀값이 로그에 남지 않게).
 */
public class ProductionSettingsCheck implements EnvironmentPostProcessor, Ordered {

	static final List<String> REQUIRED = List.of("DB_HOST", "DB_USERNAME", "DB_PASSWORD", "JWT_SECRET", "ANTHROPIC_API_KEY",
		"GOOGLE_CLIENT_ID", "GOOGLE_CLIENT_SECRET", "GOOGLE_REDIRECT_URI",
		"KAKAO_CLIENT_ID", "KAKAO_CLIENT_SECRET", "KAKAO_REDIRECT_URI", "FRONTEND_URL", "REFRESH_COOKIE_PATH",
		"MAIL_HOST", "MAIL_PORT", "MAIL_USERNAME", "MAIL_PASSWORD", "MAIL_FROM", "STORAGE_BUCKET");

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		if (!environment.acceptsProfiles(Profiles.of("prod"))) {
			return;
		}
		List<String> problems = findProblems(environment);
		if (!problems.isEmpty()) {
			throw new IllegalStateException("운영 설정이 올바르지 않아 기동하지 않습니다:\n- " + String.join("\n- ", problems));
		}
	}

	static List<String> findProblems(Environment environment) {
		List<String> problems = new ArrayList<>();
		for (String name : REQUIRED) {
			if (!StringUtils.hasText(environment.getProperty(name))) {
				problems.add(name + ": 값이 없습니다");
			}
		}
		for (String name : List.of("FRONTEND_URL", "GOOGLE_REDIRECT_URI", "KAKAO_REDIRECT_URI")) {
			String value = environment.getProperty(name);
			if (StringUtils.hasText(value) && !value.startsWith("https://")) {
				problems.add(name + ": https:// 주소여야 합니다");
			}
		}
		// 인증서 확인을 끄는 것은 이 컴퓨터나 같은 Docker 네트워크의 DB(점이 없는 이름)일 때만 허용한다
		String sslMode = environment.getProperty("DB_SSL_MODE");
		String dbHost = environment.getProperty("DB_HOST");
		if (StringUtils.hasText(sslMode) && !sslMode.equals("verify-full") && StringUtils.hasText(dbHost)
			&& dbHost.contains(".") && !dbHost.equals("127.0.0.1")) {
			problems.add("DB_SSL_MODE: 원격 DB에는 verify-full만 쓸 수 있습니다(비워 두면 verify-full)");
		}
		// 환경변수가 아니라 앱이 실제로 쓰는 최종 값을 본다(다른 설정이 환경변수보다 우선할 수 있다)
		String chatLimit = environment.getProperty("chat.free.daily-limit");
		if (StringUtils.hasText(chatLimit) && !chatLimit.strip().matches("0*[1-9]\\d*")) {
			problems.add("CHAT_FREE_DAILY_LIMIT: 1 이상이어야 합니다(0 이하면 자유 채팅 한도가 꺼져 AI 비용이 제한되지 않습니다)");
		}
		return problems;
	}

	// application-prod.yaml 등 설정 파일을 읽고 활성 프로필이 정해진 뒤에 확인한다
	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}
}
