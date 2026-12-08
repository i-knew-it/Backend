package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// FCM 발송 설정 검증. DB 없이 이 설정 클래스만 띄운다(실제 FCM·네트워크는 부르지 않는다).
// 서비스 계정 파일은 테스트가 만든 가짜 키로 임시 디렉터리에 쓴다
class FirebaseConfigTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(FirebaseConfig.class);

	@TempDir
	Path tempDir;

	private Path writeFakeServiceAccount() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		KeyPair keyPair = generator.generateKeyPair();
		String pem = "-----BEGIN PRIVATE KEY-----\n"
			+ Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(keyPair.getPrivate().getEncoded())
			+ "\n-----END PRIVATE KEY-----\n";
		String json = "{\"type\":\"service_account\",\"project_id\":\"test-project\",\"private_key_id\":\"key-id\","
			+ "\"private_key\":\"" + pem.replace("\n", "\\n") + "\","
			+ "\"client_email\":\"test@test-project.iam.gserviceaccount.com\",\"client_id\":\"1\","
			+ "\"token_uri\":\"https://oauth2.googleapis.com/token\"}";
		Path file = tempDir.resolve("service-account.json");
		Files.writeString(file, json);
		return file;
	}

	@Test
	void 서비스_계정_경로가_비어_있으면_발송을_끈_채_기동한다() {
		runner.withPropertyValues("firebase.credentials-path=").run(context -> {
			assertThat(context).hasNotFailed();
			PushSender sender = context.getBean(PushSender.class);
			assertThat(sender).isInstanceOf(DisabledPushSender.class);
			assertThat(sender.isEnabled()).isFalse();
		});
	}

	@Test
	void 서비스_계정_설정_자체가_없어도_발송을_끈_채_기동한다() {
		runner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBean(PushSender.class).isEnabled()).isFalse();
		});
	}

	@Test
	void 서비스_계정_파일이_있으면_FCM_발송기를_켠다() throws Exception {
		Path file = writeFakeServiceAccount();

		runner.withPropertyValues("firebase.credentials-path=" + file).run(context -> {
			assertThat(context).hasNotFailed();
			PushSender sender = context.getBean(PushSender.class);
			assertThat(sender).isInstanceOf(FcmHttpPushSender.class);
			assertThat(sender.isEnabled()).isTrue();
		});
	}

	@Test
	void FCM_호출에_유한한_타임아웃을_기본으로_설정한다() throws Exception {
		Path file = writeFakeServiceAccount();

		runner.withPropertyValues("firebase.credentials-path=" + file).run(context -> {
			FcmHttpPushSender sender = (FcmHttpPushSender) context.getBean(PushSender.class);
			assertThat(sender.connectTimeout()).isEqualTo(Duration.ofMillis(5000));
			assertThat(sender.requestTimeout()).isEqualTo(Duration.ofMillis(10000));
		});
	}

	@Test
	void 타임아웃은_설정으로_바꿀_수_있다() throws Exception {
		Path file = writeFakeServiceAccount();

		runner.withPropertyValues("firebase.credentials-path=" + file, "firebase.connect-timeout-ms=1000",
			"firebase.request-timeout-ms=2000").run(context -> {
				FcmHttpPushSender sender = (FcmHttpPushSender) context.getBean(PushSender.class);
				assertThat(sender.connectTimeout()).isEqualTo(Duration.ofMillis(1000));
				assertThat(sender.requestTimeout()).isEqualTo(Duration.ofMillis(2000));
			});
	}

	@Test
	void FCM_주소가_https가_아니면_기동을_실패시킨다() throws Exception {
		Path file = writeFakeServiceAccount();

		runner.withPropertyValues("firebase.credentials-path=" + file, "firebase.fcm-base-url=http://fcm.example.com")
			.run(context -> {
				assertThat(context).hasFailed();
				assertThat(context.getStartupFailure()).hasStackTraceContaining("https 주소여야 합니다");
			});
		// 서비스 계정이 없어 발송이 꺼진 상태에서는 주소를 보지 않는다
		runner.withPropertyValues("firebase.credentials-path=", "firebase.fcm-base-url=http://fcm.example.com")
			.run(context -> assertThat(context).hasNotFailed());
	}

	@Test
	void 서비스_계정이_아닌_자격_증명이면_기동을_실패시킨다() throws Exception {
		Path file = tempDir.resolve("user.json");
		Files.writeString(file, "{\"type\":\"authorized_user\",\"client_id\":\"a\",\"client_secret\":\"b\","
			+ "\"refresh_token\":\"c\"}");

		runner.withPropertyValues("firebase.credentials-path=" + file).run(context -> {
			assertThat(context).hasFailed();
			assertThat(context.getStartupFailure()).hasStackTraceContaining("서비스 계정 JSON이어야 합니다");
		});
	}

	@Test
	void 경로를_줬는데_파일을_읽을_수_없으면_조용히_끄지_않고_기동을_실패시킨다() {
		runner.withPropertyValues("firebase.credentials-path=" + tempDir.resolve("없는-파일.json")).run(context -> {
			assertThat(context).hasFailed();
			assertThat(context.getStartupFailure()).hasStackTraceContaining("서비스 계정 파일을 읽을 수 없습니다");
		});
	}
}
