package com.example.iknewit.notification;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * FCM HTTP v1(`POST /v1/projects/{projectId}/messages:send`)을 토큰마다 한 번씩만 호출하는 {@link PushSender}.
 * Firebase Admin SDK의 `FirebaseMessaging`을 쓰지 않는 이유: SDK는 HTTP 503을 호출 안에서 최대 4번 자동으로 다시 보내고(끄는
 * 공개 설정이 없다) 앱에는 최종 결과만 알려 준다. 그러면 첫 503으로 FCM이 이미 처리했을 수 있는데도 앱이 같은 알림을 다시 보내거나,
 * 재시도가 DNS 오류로 끝났을 때 처음의 503을 못 보고 확정 실패로 오판해 선점을 풀 수 있다. 여기서는 재시도를 하지 않으므로 응답
 * 상태가 그대로 분류에 쓰인다. 인증은 서비스 계정 {@link GoogleCredentials}(OAuth 토큰)를 그대로 쓴다.
 * 토큰 값·알림 내용·응답 본문은 로그에 남기지 않는다.
 */
public class FcmHttpPushSender implements PushSender {

	private static final Logger log = LoggerFactory.getLogger(FcmHttpPushSender.class);

	// Retry-After를 따르는 최대 시간(알림 시각 윈도우보다 길게 기다릴 이유가 없고, 잘못된 큰 값이 알림을 막지 않게 한다)
	private static final Duration MAX_RETRY_AFTER = Duration.ofHours(1);

	/** 한 토큰의 발송 결과 */
	enum Outcome {
		/** FCM이 받아들였다 */
		SUCCESS,
		/** 토큰이 만료·등록 해제됐거나 형식이 틀렸다(지울 토큰). FCM이 받지 않았다 */
		INVALID_TOKEN,
		/** FCM이 받지 않았음이 확실한 실패(인증·할당량·요청 전 연결 실패 등). 다시 시도해도 중복되지 않는다 */
		FAILED,
		/** 처리 여부를 알 수 없다(서버 오류·응답 대기 중 끊김 등). 다시 보내면 중복될 수 있다 */
		UNCERTAIN
	}

	private final GoogleCredentials credentials;
	private final URI sendUri;
	private final HttpClient httpClient;
	private final Duration requestTimeout;
	private final Duration connectTimeout;
	private final ObjectMapper objectMapper = JsonMapper.builder().build();

	public FcmHttpPushSender(GoogleCredentials credentials, String projectId, URI baseUri, Duration connectTimeout,
		Duration requestTimeout) {
		this.credentials = credentials;
		this.sendUri = URI.create(baseUri.toString().replaceAll("/+$", "") + "/v1/projects/" + projectId + "/messages:send");
		this.connectTimeout = connectTimeout;
		this.requestTimeout = requestTimeout;
		// 연결에 시간 제한이 없으면 응답 없는 FCM이 알림 순회 스레드를 무한히 붙잡는다
		this.httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
	}

	Duration connectTimeout() {
		return connectTimeout;
	}

	Duration requestTimeout() {
		return requestTimeout;
	}

	@Override
	public boolean isEnabled() {
		return true;
	}

	@Override
	public PushResult send(List<String> tokens, PushMessage message) {
		if (tokens.isEmpty()) {
			return new PushResult(0, 0, List.of());
		}
		String accessToken;
		try {
			accessToken = accessToken();
		} catch (IOException | RuntimeException e) {
			// 인증 토큰을 못 받았으면 FCM에 요청이 나가지 않았다: 확정 실패(토큰은 멀쩡하므로 지우지 않는다)
			log.warn("FCM 인증 토큰을 얻지 못했습니다: {}", e.getClass().getSimpleName());
			return PushResult.allFailed(tokens.size());
		}

		int success = 0;
		int failure = 0;
		int uncertain = 0;
		Instant retryAfter = null;
		List<String> invalid = new ArrayList<>();
		for (int i = 0; i < tokens.size(); i++) {
			Outcome outcome;
			try {
				Attempt attempt = sendOne(accessToken, tokens.get(i), message);
				outcome = attempt.outcome();
				// 토큰마다 다른 값을 주면 가장 늦은 시각을 따른다(그 전에 다시 보내면 어느 한쪽은 또 429다)
				if (attempt.retryAfter() != null && (retryAfter == null || attempt.retryAfter().isAfter(retryAfter))) {
					retryAfter = attempt.retryAfter();
				}
			} catch (InterruptedException e) {
				// 중단되면 이 토큰은 보냈는지 알 수 없고 나머지는 아직 보내지 않았다
				Thread.currentThread().interrupt();
				failure += tokens.size() - i;
				uncertain++;
				break;
			}
			switch (outcome) {
				case SUCCESS -> success++;
				case INVALID_TOKEN -> {
					failure++;
					invalid.add(tokens.get(i));
				}
				case FAILED -> failure++;
				case UNCERTAIN -> {
					failure++;
					uncertain++;
				}
			}
		}
		return new PushResult(success, failure, invalid, uncertain, retryAfter);
	}

	private String accessToken() throws IOException {
		credentials.refreshIfExpired();
		AccessToken token = credentials.getAccessToken();
		if (token == null) {
			throw new IOException("access token is missing");
		}
		return token.getTokenValue();
	}

	/** 한 토큰의 결과와, 429일 때 FCM이 알려 준 재시도 가능 시각(없으면 null) */
	private record Attempt(Outcome outcome, Instant retryAfter) {
		static Attempt of(Outcome outcome) {
			return new Attempt(outcome, null);
		}
	}

	private Attempt sendOne(String accessToken, String token, PushMessage message) throws InterruptedException {
		Map<String, Object> fcmMessage = new LinkedHashMap<>();
		fcmMessage.put("token", token);
		fcmMessage.put("notification", Map.of("title", message.title(), "body", message.body()));
		if (!message.data().isEmpty()) {
			fcmMessage.put("data", message.data());
		}
		HttpRequest request = HttpRequest.newBuilder(sendUri)
			.timeout(requestTimeout)
			.header("Authorization", "Bearer " + accessToken)
			.header("Content-Type", "application/json; charset=UTF-8")
			.POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(Map.of("message", fcmMessage)),
				StandardCharsets.UTF_8))
			.build();
		// JDK HttpRequest.timeout은 응답 헤더를 받을 때까지만 보장하고 본문 수신은 덮지 않는다(헤더 뒤 본문이 멈추면 send가
		// 끝나지 않는다). 그래서 sendAsync의 전체 완료에 시간 제한을 걸고, 넘으면 요청을 취소해 불명확으로 본다
		CompletableFuture<HttpResponse<String>> future = httpClient.sendAsync(request,
			HttpResponse.BodyHandlers.ofString());
		try {
			HttpResponse<String> response = future.get(requestTimeout.toMillis(), TimeUnit.MILLISECONDS);
			Outcome outcome = classify(response.statusCode(), response.body());
			if (outcome != Outcome.SUCCESS && outcome != Outcome.INVALID_TOKEN) {
				log.warn("FCM 발송이 실패했습니다: status={}, outcome={}", response.statusCode(), outcome);
			}
			// 429(할당량 초과)는 FCM이 받지 않은 확정 실패라 선점은 풀리지만, 알려 준 시각 전에는 다시 보내지 않게 시각을 남긴다
			Instant retryAfter = response.statusCode() == 429
				? parseRetryAfter(response.headers().firstValue("Retry-After").orElse(null), Instant.now())
				: null;
			return new Attempt(outcome, retryAfter);
		} catch (TimeoutException e) {
			// 요청은 나갔고 응답이 끝나지 않았다: FCM이 이미 처리했을 수 있다
			future.cancel(true);
			log.warn("FCM 응답이 제한 시간 안에 끝나지 않았습니다: outcome={}", Outcome.UNCERTAIN);
			return Attempt.of(Outcome.UNCERTAIN);
		} catch (ExecutionException e) {
			if (e.getCause() instanceof IOException io) {
				Outcome outcome = classify(io);
				log.warn("FCM 호출이 실패했습니다: {}, outcome={}", io.getClass().getSimpleName(), outcome);
				return Attempt.of(outcome);
			}
			// 원인을 알 수 없는 예외는 보냈는지 알 수 없는 것으로 본다(중복 발송보다 안전한 쪽)
			log.warn("FCM 호출이 실패했습니다: {}", e.getCause() == null ? "unknown" : e.getCause().getClass().getSimpleName());
			return Attempt.of(Outcome.UNCERTAIN);
		} catch (InterruptedException e) {
			future.cancel(true);
			throw e;
		} catch (RuntimeException e) {
			future.cancel(true);
			log.warn("FCM 호출이 실패했습니다: {}", e.getClass().getSimpleName());
			return Attempt.of(Outcome.UNCERTAIN);
		}
	}

	/**
	 * `Retry-After` 헤더(초 단위 또는 HTTP 날짜)를 "이 시각 전에는 다시 보내지 않는" 시각으로 바꾼다. 없거나 해석할 수 없거나
	 * 이미 지난 값이면 null이다(기다릴 이유가 없으므로 평소처럼 다음 주기에 다시 시도). 값이 터무니없이 커도 한 시간으로 자른다.
	 */
	static Instant parseRetryAfter(String header, Instant now) {
		if (header == null || header.isBlank()) {
			return null;
		}
		String value = header.trim();
		Instant until;
		if (value.matches("\\d+")) {
			// 자릿수가 많아 long을 넘는 값도 상한으로 처리한다
			long seconds = value.length() > 9 ? MAX_RETRY_AFTER.toSeconds() : Long.parseLong(value);
			until = now.plusSeconds(Math.min(seconds, MAX_RETRY_AFTER.toSeconds()));
		} else {
			try {
				until = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
			} catch (DateTimeParseException e) {
				return null;
			}
			if (until.isAfter(now.plus(MAX_RETRY_AFTER))) {
				until = now.plus(MAX_RETRY_AFTER);
			}
		}
		return until.isAfter(now) ? until : null;
	}

	/**
	 * HTTP 응답을 분류한다. 200은 성공, 404(errorCode UNREGISTERED)·400(errorCode INVALID_ARGUMENT)은 지울 토큰이다.
	 * 그 밖의 4xx(인증 401·403, 할당량 429, 잘못된 요청 등)는 FCM이 받지 않은 것이라 확정 실패다. 5xx(500·503·504)와 알 수 없는
	 * 상태는 FCM이 이미 처리했을 수 있어 불명확이다(503도 한 번만 호출하므로 그대로 불명확이다).
	 */
	static Outcome classify(int status, String body) {
		if (status == 200) {
			return Outcome.SUCCESS;
		}
		if (status == 404 && "UNREGISTERED".equals(fcmErrorCode(body))) {
			return Outcome.INVALID_TOKEN;
		}
		if (status == 400 && "INVALID_ARGUMENT".equals(fcmErrorCode(body))) {
			return Outcome.INVALID_TOKEN;
		}
		if (status >= 400 && status < 500) {
			return Outcome.FAILED;
		}
		return Outcome.UNCERTAIN;
	}

	/**
	 * 호출 예외를 분류한다. 연결을 맺지 못한 실패(연결 거부·DNS·경로 오류·연결 시간 초과)는 요청이 나가지 않았으므로 확정
	 * 실패이고, 요청을 보낸 뒤 응답을 기다리다 끊긴 것(읽기 시간 초과·그 밖의 IO 오류)은 불명확이다.
	 */
	static Outcome classify(IOException e) {
		if (e instanceof ConnectException || e instanceof HttpConnectTimeoutException) {
			return Outcome.FAILED;
		}
		return Outcome.UNCERTAIN;
	}

	// error.details[].errorCode (type.googleapis.com/google.firebase.fcm.v1.FcmError). 본문을 해석하지 못하면 null
	private static String fcmErrorCode(String body) {
		if (body == null || body.isBlank()) {
			return null;
		}
		try {
			JsonNode details = JsonMapper.builder().build().readTree(body).path("error").path("details");
			for (JsonNode detail : details) {
				JsonNode code = detail.path("errorCode");
				if (code.isString()) {
					return code.asString();
				}
			}
		} catch (JacksonException e) {
			return null;
		}
		return null;
	}
}
