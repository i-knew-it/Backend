package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.firebase.FirebaseApp;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// Firebase 초기화 설정 검증. DB 없이 이 설정 클래스만 띄운다(실제 FCM·네트워크는 부르지 않는다).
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
			assertThat(context).doesNotHaveBean(FirebaseApp.class);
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
	void 서비스_계정_파일이_있으면_Firebase를_초기화하고_발송을_켠다() throws Exception {
		Path file = writeFakeServiceAccount();

		runner.withPropertyValues("firebase.credentials-path=" + file).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(FirebaseApp.class);
			PushSender sender = context.getBean(PushSender.class);
			assertThat(sender).isInstanceOf(FirebasePushSender.class);
			assertThat(sender.isEnabled()).isTrue();
		});

		// 컨텍스트가 닫히면 FirebaseApp도 정리되어 같은 JVM의 다른 컨텍스트가 다시 초기화할 수 있다
		assertThat(FirebaseApp.getApps()).isEmpty();
	}

	@Test
	void FCM_호출에_유한한_타임아웃을_기본으로_설정한다() throws Exception {
		Path file = writeFakeServiceAccount();

		runner.withPropertyValues("firebase.credentials-path=" + file).run(context -> {
			FirebaseApp app = context.getBean(FirebaseApp.class);
			assertThat(app.getOptions().getConnectTimeout()).isEqualTo(5000);
			assertThat(app.getOptions().getReadTimeout()).isEqualTo(10000);
			assertThat(app.getOptions().getWriteTimeout()).isEqualTo(10000);
		});
	}

	@Test
	void 타임아웃은_설정으로_바꿀_수_있다() throws Exception {
		Path file = writeFakeServiceAccount();

		runner.withPropertyValues("firebase.credentials-path=" + file, "firebase.connect-timeout-ms=1000",
			"firebase.read-timeout-ms=2000", "firebase.write-timeout-ms=3000").run(context -> {
				FirebaseApp app = context.getBean(FirebaseApp.class);
				assertThat(app.getOptions().getConnectTimeout()).isEqualTo(1000);
				assertThat(app.getOptions().getReadTimeout()).isEqualTo(2000);
				assertThat(app.getOptions().getWriteTimeout()).isEqualTo(3000);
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
