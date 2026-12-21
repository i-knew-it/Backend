package com.example.iknewit.notification;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * FCM 발송 설정. {@code firebase.credentials-path}(환경변수 FIREBASE_CREDENTIALS_PATH)에 서비스 계정 JSON 경로가 있을 때만
 * 발송을 켜고, 비어 있으면 발송을 끈 채로 기동한다. 경로를 줬는데 파일을 읽을 수 없거나 서비스 계정이 아니면 조용히 꺼 두지 않고
 * 기동을 실패시켜서 운영에서 설정 실수를 바로 알 수 있게 한다. FCM은 SDK 없이 HTTP v1로 직접 호출한다({@link FcmHttpPushSender}).
 */
@Configuration
public class FirebaseConfig {

	private static final Logger log = LoggerFactory.getLogger(FirebaseConfig.class);

	private static final String MESSAGING_SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

	@Bean
	PushSender pushSender(@Value("${firebase.credentials-path:}") String credentialsPath,
		@Value("${firebase.fcm-base-url:https://fcm.googleapis.com}") String baseUrl,
		@Value("${firebase.connect-timeout-ms:5000}") int connectTimeoutMs,
		@Value("${firebase.request-timeout-ms:10000}") int requestTimeoutMs) {
		if (credentialsPath == null || credentialsPath.isBlank()) {
			log.warn("firebase.credentials-path가 설정되지 않아 푸시 알림 발송이 꺼져 있습니다.");
			return new DisabledPushSender();
		}
		// OAuth Bearer 토큰이 평문으로 나가지 않게 운영 설정 경로에서는 HTTPS만 허용한다(로컬 HTTP 테스트는 발송기를 직접 만든다)
		URI base = URI.create(baseUrl);
		if (!"https".equalsIgnoreCase(base.getScheme()) || base.getHost() == null) {
			throw new IllegalStateException("firebase.fcm-base-url은 https 주소여야 합니다.");
		}
		try (InputStream in = new FileInputStream(credentialsPath)) {
			GoogleCredentials credentials = GoogleCredentials.fromStream(in);
			if (!(credentials instanceof ServiceAccountCredentials serviceAccount) || serviceAccount.getProjectId() == null) {
				throw new IllegalStateException("firebase.credentials-path는 project_id가 있는 서비스 계정 JSON이어야 합니다.");
			}
			return new FcmHttpPushSender(credentials.createScoped(List.of(MESSAGING_SCOPE)), serviceAccount.getProjectId(),
				base, Duration.ofMillis(connectTimeoutMs), Duration.ofMillis(requestTimeoutMs));
		} catch (IOException e) {
			throw new IllegalStateException("firebase.credentials-path의 서비스 계정 파일을 읽을 수 없습니다: " + credentialsPath, e);
		}
	}
}
