package com.example.iknewit.notification;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Firebase 초기화. {@code firebase.credentials-path}(환경변수 FIREBASE_CREDENTIALS_PATH)에 서비스 계정 JSON 경로가
 * 있을 때만 FirebaseApp을 만들고, 비어 있으면 발송을 끈 채로 기동한다. 경로를 줬는데 파일을 읽을 수 없으면 조용히 꺼 두지
 * 않고 기동을 실패시켜서 운영에서 설정 실수를 바로 알 수 있게 한다.
 */
@Configuration
public class FirebaseConfig {

	private static final Logger log = LoggerFactory.getLogger(FirebaseConfig.class);

	@Bean(destroyMethod = "delete")
	@ConditionalOnExpression("!'${firebase.credentials-path:}'.isBlank()")
	FirebaseApp firebaseApp(@Value("${firebase.credentials-path}") String credentialsPath,
		@Value("${firebase.connect-timeout-ms:5000}") int connectTimeoutMs,
		@Value("${firebase.read-timeout-ms:10000}") int readTimeoutMs,
		@Value("${firebase.write-timeout-ms:10000}") int writeTimeoutMs) {
		try (InputStream in = new FileInputStream(credentialsPath)) {
			// 타임아웃이 없으면 응답 없는 FCM 호출이 스케줄러 스레드를 무한히 붙잡아 다른 주기 작업까지 멈춘다
			FirebaseOptions options = FirebaseOptions.builder()
				.setCredentials(GoogleCredentials.fromStream(in))
				.setConnectTimeout(connectTimeoutMs)
				.setReadTimeout(readTimeoutMs)
				.setWriteTimeout(writeTimeoutMs)
				.build();
			return FirebaseApp.initializeApp(options);
		} catch (IOException e) {
			throw new IllegalStateException("firebase.credentials-path의 서비스 계정 파일을 읽을 수 없습니다: " + credentialsPath, e);
		}
	}

	@Bean
	PushSender pushSender(ObjectProvider<FirebaseApp> firebaseApp) {
		FirebaseApp app = firebaseApp.getIfAvailable();
		if (app == null) {
			log.warn("firebase.credentials-path가 설정되지 않아 푸시 알림 발송이 꺼져 있습니다.");
			return new DisabledPushSender();
		}
		return new FirebasePushSender(FirebaseMessaging.getInstance(app));
	}
}
