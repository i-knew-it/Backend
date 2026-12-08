package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.iknewit.notification.FcmHttpPushSender.Outcome;
import com.example.iknewit.notification.PushSender.PushMessage;
import com.example.iknewit.notification.PushSender.PushResult;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

// FCM HTTP v1 호출과 응답 분류 검증. 실제 FCM 대신 로컬 HTTP 서버가 요청 수를 세고 상태를 돌려준다.
// 핵심: 어떤 응답이든(503 포함) 토큰마다 요청이 정확히 한 번만 나간다(SDK처럼 몰래 다시 보내지 않는다)
class FcmHttpPushSenderTest {

	private static final PushMessage MESSAGE = new PushMessage("제목", "본문", Map.of("type", "X"));
	private static final String UNREGISTERED = "{\"error\":{\"code\":404,\"status\":\"NOT_FOUND\",\"details\":[{\"@type\":"
		+ "\"type.googleapis.com/google.firebase.fcm.v1.FcmError\",\"errorCode\":\"UNREGISTERED\"}]}}";
	private static final String INVALID_ARGUMENT = "{\"error\":{\"code\":400,\"status\":\"INVALID_ARGUMENT\",\"details\":["
		+ "{\"@type\":\"type.googleapis.com/google.firebase.fcm.v1.FcmError\",\"errorCode\":\"INVALID_ARGUMENT\"}]}}";

	private HttpServer server;
	private final AtomicInteger requests = new AtomicInteger();
	private final List<String> authorizations = new CopyOnWriteArrayList<>();
	private final List<String> bodies = new CopyOnWriteArrayList<>();

	@AfterEach
	void stopServer() {
		if (server != null) {
			server.stop(0);
		}
	}

	private record Reply(int status, String body, long delayMillis, String retryAfter) {
		Reply(int status, String body) {
			this(status, body, 0, null);
		}

		Reply(int status, String body, long delayMillis) {
			this(status, body, delayMillis, null);
		}
	}

	// 토큰(요청 본문의 "token")에 따라 응답을 정하는 서버
	private URI startServer(Function<String, Reply> replies) throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			requests.incrementAndGet();
			authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			bodies.add(exchange.getRequestURI().getPath() + " " + body);
			String token = body.replaceAll(".*\"token\":\"([^\"]*)\".*", "$1");
			Reply reply = replies.apply(token);
			try {
				if (reply.delayMillis() > 0) {
					Thread.sleep(reply.delayMillis());
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			if (reply.retryAfter() != null) {
				exchange.getResponseHeaders().add("Retry-After", reply.retryAfter());
			}
			exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
			if (bytes.length > 0) {
				exchange.getResponseBody().write(bytes);
			}
			exchange.close();
		});
		server.start();
		return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
	}

	private static GoogleCredentials credentials() {
		return GoogleCredentials.create(new AccessToken("test-access-token", new Date(System.currentTimeMillis() + 3_600_000)));
	}

	private static FcmHttpPushSender sender(URI base, Duration requestTimeout) {
		return new FcmHttpPushSender(credentials(), "test-project", base, Duration.ofSeconds(2), requestTimeout);
	}

	@Test
	void 토큰마다_요청을_한_번씩_보내고_인증_헤더와_본문_형식을_지킨다() throws Exception {
		URI base = startServer(token -> new Reply(200, "{\"name\":\"projects/test-project/messages/1\"}"));

		PushResult result = sender(base, Duration.ofSeconds(5)).send(List.of("t1", "t2"), MESSAGE);

		assertThat(result).isEqualTo(new PushResult(2, 0, List.of(), 0));
		assertThat(requests.get()).isEqualTo(2);
		assertThat(authorizations).containsOnly("Bearer test-access-token");
		assertThat(bodies.get(0)).startsWith("/v1/projects/test-project/messages:send ");
		assertThat(bodies.get(0)).contains("\"token\":\"t1\"", "\"title\":\"제목\"", "\"body\":\"본문\"", "\"type\":\"X\"");
	}

	@Test
	void HTTP_503이어도_다시_보내지_않고_불명확으로_본다() throws Exception {
		// SDK는 503을 몰래 최대 4번 다시 보냈다. 여기서는 정확히 한 번이고 선점을 유지하게 불명확으로 센다
		URI base = startServer(token -> new Reply(503, "{\"error\":{\"code\":503,\"status\":\"UNAVAILABLE\"}}"));

		PushResult result = sender(base, Duration.ofSeconds(5)).send(List.of("t1"), MESSAGE);

		assertThat(requests.get()).isEqualTo(1);
		assertThat(result).isEqualTo(PushResult.allUncertain(1));
	}

	@Test
	void 전_토큰이_5xx여도_토큰마다_한_번씩만_보낸다() throws Exception {
		URI base = startServer(token -> new Reply(500, "{}"));

		PushResult result = sender(base, Duration.ofSeconds(5)).send(List.of("a", "b", "c"), MESSAGE);

		assertThat(requests.get()).isEqualTo(3);
		assertThat(result).isEqualTo(PushResult.allUncertain(3));
	}

	@Test
	void 토큰별_결과를_섞어서_센다() throws Exception {
		URI base = startServer(token -> switch (token) {
			case "ok" -> new Reply(200, "{}");
			case "gone" -> new Reply(404, UNREGISTERED);
			case "bad" -> new Reply(400, INVALID_ARGUMENT);
			case "auth" -> new Reply(401, "{\"error\":{\"code\":401}}");
			case "quota" -> new Reply(429, "{\"error\":{\"code\":429}}");
			default -> new Reply(503, "");
		});

		PushResult result = sender(base, Duration.ofSeconds(5)).send(List.of("ok", "gone", "bad", "auth", "quota", "down"),
			MESSAGE);

		assertThat(result.successCount()).isEqualTo(1);
		assertThat(result.failureCount()).isEqualTo(5);
		assertThat(result.invalidTokens()).containsExactly("gone", "bad");
		// 인증·할당량은 확정 실패라 불명확이 아니다. 503만 불명확이다
		assertThat(result.uncertainCount()).isEqualTo(1);
		assertThat(requests.get()).isEqualTo(6);
	}

	@Test
	void 할당량_초과_429의_Retry_After를_재시도_가능_시각으로_돌려주고_확정_실패로_센다() throws Exception {
		URI base = startServer(token -> new Reply(429, "{\"error\":{\"code\":429}}", 0, "120"));

		Instant before = Instant.now();
		PushResult result = sender(base, Duration.ofSeconds(5)).send(List.of("t1"), MESSAGE);
		Instant after = Instant.now();

		// 429는 확정 실패(선점을 풀 수 있다)이고, 알려 준 120초 뒤가 재시도 가능 시각이다
		assertThat(result.failureCount()).isEqualTo(1);
		assertThat(result.uncertainCount()).isZero();
		assertThat(result.retryAfter()).isBetween(before.plusSeconds(120), after.plusSeconds(120));
		assertThat(requests.get()).isEqualTo(1);
	}

	@Test
	void 토큰마다_Retry_After가_다르면_가장_늦은_시각을_따른다() throws Exception {
		URI base = startServer(token -> new Reply(429, "{}", 0, token.equals("a") ? "30" : "300"));

		Instant before = Instant.now();
		PushResult result = sender(base, Duration.ofSeconds(5)).send(List.of("a", "b"), MESSAGE);

		assertThat(result.retryAfter()).isAfterOrEqualTo(before.plusSeconds(300));
	}

	@Test
	void 상태가_429가_아니거나_Retry_After가_없으면_재시도_시각을_남기지_않는다() throws Exception {
		URI base = startServer(token -> switch (token) {
			case "noHeader" -> new Reply(429, "{}");
			case "unavailable" -> new Reply(503, "{}", 0, "60");
			default -> new Reply(200, "{}", 0, "60");
		});

		assertThat(sender(base, Duration.ofSeconds(5)).send(List.of("noHeader"), MESSAGE).retryAfter()).isNull();
		// 503·200에 붙은 Retry-After는 쓰지 않는다(503은 불명확으로 선점을 유지하고, 성공은 다시 보내지 않는다)
		assertThat(sender(base, Duration.ofSeconds(5)).send(List.of("unavailable"), MESSAGE).retryAfter()).isNull();
		assertThat(sender(base, Duration.ofSeconds(5)).send(List.of("ok"), MESSAGE).retryAfter()).isNull();
	}

	@Test
	void Retry_After_헤더_해석_규칙() {
		Instant now = Instant.parse("2030-01-01T00:00:00Z");

		assertThat(FcmHttpPushSender.parseRetryAfter("90", now)).isEqualTo(now.plusSeconds(90));
		assertThat(FcmHttpPushSender.parseRetryAfter(" 90 ", now)).isEqualTo(now.plusSeconds(90));
		// HTTP 날짜 형식
		assertThat(FcmHttpPushSender.parseRetryAfter("Tue, 01 Jan 2030 00:05:00 GMT", now))
			.isEqualTo(now.plusSeconds(300));
		// 너무 큰 값은 한 시간으로 자른다(자릿수가 long을 넘어도)
		assertThat(FcmHttpPushSender.parseRetryAfter("999999", now)).isEqualTo(now.plusSeconds(3600));
		assertThat(FcmHttpPushSender.parseRetryAfter("99999999999999999999", now)).isEqualTo(now.plusSeconds(3600));
		assertThat(FcmHttpPushSender.parseRetryAfter("Wed, 01 Jan 2031 00:00:00 GMT", now)).isEqualTo(now.plusSeconds(3600));
		// 없음·빈 값·해석 불가·0초·음수·이미 지난 날짜는 기다릴 이유가 없다
		assertThat(FcmHttpPushSender.parseRetryAfter(null, now)).isNull();
		assertThat(FcmHttpPushSender.parseRetryAfter("  ", now)).isNull();
		assertThat(FcmHttpPushSender.parseRetryAfter("soon", now)).isNull();
		assertThat(FcmHttpPushSender.parseRetryAfter("0", now)).isNull();
		assertThat(FcmHttpPushSender.parseRetryAfter("-5", now)).isNull();
		assertThat(FcmHttpPushSender.parseRetryAfter("Mon, 31 Dec 2029 23:00:00 GMT", now)).isNull();
	}

	@Test
	void 응답을_기다리다_시간이_초과되면_불명확으로_본다() throws Exception {
		URI base = startServer(token -> new Reply(200, "{}", 1500));

		PushResult result = sender(base, Duration.ofMillis(300)).send(List.of("slow"), MESSAGE);

		assertThat(result).isEqualTo(PushResult.allUncertain(1));
		assertThat(requests.get()).isEqualTo(1);
	}

	@Test
	void 헤더를_받은_뒤_본문이_멈추면_전체_제한_시간_뒤에_취소하고_불명확으로_본다() throws Exception {
		// JDK의 요청 타임아웃은 헤더까지만 덮는다(본문이 멈추면 send가 끝나지 않는다). 헤더만 보내고 본문을 멈추는 서버
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			requests.incrementAndGet();
			exchange.sendResponseHeaders(200, 100);
			exchange.getResponseBody().write('x');
			exchange.getResponseBody().flush();
			try {
				Thread.sleep(4000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			exchange.close();
		});
		server.start();
		URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());

		long start = System.nanoTime();
		PushResult result = sender(base, Duration.ofMillis(500)).send(List.of("stalled"), MESSAGE);
		long elapsedMillis = Duration.ofNanos(System.nanoTime() - start).toMillis();

		assertThat(result).isEqualTo(PushResult.allUncertain(1));
		// 본문이 끝나기(4초) 한참 전에 제한 시간(0.5초)으로 끝난다
		assertThat(elapsedMillis).isLessThan(2500);
		assertThat(requests.get()).isEqualTo(1);
	}

	@Test
	void 연결을_맺지_못하면_확정_실패로_본다() throws Exception {
		// 열었다 닫은 포트: 연결이 거부되어 요청이 나가지 않았다
		URI base = startServer(token -> new Reply(200, "{}"));
		server.stop(0);

		PushResult result = sender(base, Duration.ofSeconds(2)).send(List.of("a", "b"), MESSAGE);

		assertThat(result).isEqualTo(PushResult.allFailed(2));
		assertThat(result.invalidTokens()).isEmpty();
	}

	@Test
	void 인증_토큰을_얻지_못하면_요청을_보내지_않고_확정_실패로_본다() throws Exception {
		URI base = startServer(token -> new Reply(200, "{}"));
		GoogleCredentials failing = mock(GoogleCredentials.class);
		org.mockito.Mockito.doThrow(new IOException("token endpoint down")).when(failing).refreshIfExpired();
		FcmHttpPushSender sender = new FcmHttpPushSender(failing, "test-project", base, Duration.ofSeconds(2),
			Duration.ofSeconds(5));

		PushResult result = sender.send(List.of("a"), MESSAGE);

		assertThat(result).isEqualTo(PushResult.allFailed(1));
		assertThat(requests.get()).isZero();
	}

	@Test
	void 토큰이_없으면_요청을_보내지_않는다() throws Exception {
		URI base = startServer(token -> new Reply(200, "{}"));

		PushResult result = sender(base, Duration.ofSeconds(5)).send(List.of(), MESSAGE);

		assertThat(result).isEqualTo(new PushResult(0, 0, List.of()));
		assertThat(requests.get()).isZero();
	}

	@Test
	void 응답_상태_분류_규칙() {
		assertThat(FcmHttpPushSender.classify(200, "{}")).isEqualTo(Outcome.SUCCESS);
		assertThat(FcmHttpPushSender.classify(404, UNREGISTERED)).isEqualTo(Outcome.INVALID_TOKEN);
		assertThat(FcmHttpPushSender.classify(400, INVALID_ARGUMENT)).isEqualTo(Outcome.INVALID_TOKEN);
		// 만료·형식 오류로 단정할 근거(errorCode)가 없으면 토큰을 지우지 않는다
		assertThat(FcmHttpPushSender.classify(404, "{\"error\":{\"status\":\"NOT_FOUND\"}}")).isEqualTo(Outcome.FAILED);
		assertThat(FcmHttpPushSender.classify(400, "not json")).isEqualTo(Outcome.FAILED);
		assertThat(FcmHttpPushSender.classify(400, "")).isEqualTo(Outcome.FAILED);
		assertThat(FcmHttpPushSender.classify(401, null)).isEqualTo(Outcome.FAILED);
		assertThat(FcmHttpPushSender.classify(403, "")).isEqualTo(Outcome.FAILED);
		assertThat(FcmHttpPushSender.classify(429, "")).isEqualTo(Outcome.FAILED);
		assertThat(FcmHttpPushSender.classify(500, "")).isEqualTo(Outcome.UNCERTAIN);
		assertThat(FcmHttpPushSender.classify(503, "")).isEqualTo(Outcome.UNCERTAIN);
		assertThat(FcmHttpPushSender.classify(504, "")).isEqualTo(Outcome.UNCERTAIN);
		assertThat(FcmHttpPushSender.classify(302, "")).isEqualTo(Outcome.UNCERTAIN);
	}

	@Test
	void 호출_예외_분류_규칙() {
		assertThat(FcmHttpPushSender.classify(new ConnectException("refused"))).isEqualTo(Outcome.FAILED);
		assertThat(FcmHttpPushSender.classify(new HttpConnectTimeoutException("connect"))).isEqualTo(Outcome.FAILED);
		assertThat(FcmHttpPushSender.classify(new HttpTimeoutException("read"))).isEqualTo(Outcome.UNCERTAIN);
		assertThat(FcmHttpPushSender.classify(new IOException("reset"))).isEqualTo(Outcome.UNCERTAIN);
	}
}
