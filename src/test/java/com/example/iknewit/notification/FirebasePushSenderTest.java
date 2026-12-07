package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.iknewit.notification.PushSender.PushMessage;
import com.example.iknewit.notification.PushSender.PushResult;
import com.google.firebase.ErrorCode;
import com.google.firebase.IncomingHttpResponse;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// FCM 응답을 토큰별 결과로 바꾸는 규칙과 호출 실패 처리 검증(실제 FCM은 부르지 않는다)
class FirebasePushSenderTest {

	private static SendResponse ok() {
		SendResponse response = mock(SendResponse.class);
		when(response.isSuccessful()).thenReturn(true);
		return response;
	}

	// HTTP 응답이 없는 예외(요청이 나가기 전의 네트워크 오류, 응답 대기 중 끊김)
	private static FirebaseMessagingException exception(MessagingErrorCode code, ErrorCode errorCode) {
		return exception(code, errorCode, false);
	}

	// withHttpResponse가 true면 서버가 HTTP 응답을 준 것이다(503 등)
	private static FirebaseMessagingException exception(MessagingErrorCode code, ErrorCode errorCode,
		boolean withHttpResponse) {
		IncomingHttpResponse httpResponse = withHttpResponse ? mock(IncomingHttpResponse.class) : null;
		FirebaseMessagingException exception = mock(FirebaseMessagingException.class);
		when(exception.getMessagingErrorCode()).thenReturn(code);
		when(exception.getErrorCode()).thenReturn(errorCode);
		when(exception.getHttpResponse()).thenReturn(httpResponse);
		return exception;
	}

	private static SendResponse failed(MessagingErrorCode code, ErrorCode errorCode) {
		return failed(exception(code, errorCode));
	}

	private static SendResponse failed(FirebaseMessagingException exception) {
		// thenReturn 인자 안에서 다른 mock에 stub을 걸면 Mockito가 거부하므로 예외는 먼저 만들어 받는다
		SendResponse response = mock(SendResponse.class);
		when(response.isSuccessful()).thenReturn(false);
		when(response.getException()).thenReturn(exception);
		return response;
	}

	private static BatchResponse batch(SendResponse... responses) {
		BatchResponse batch = mock(BatchResponse.class);
		when(batch.getResponses()).thenReturn(List.of(responses));
		return batch;
	}

	@Test
	void 만료_미등록_형식오류_토큰만_지울_토큰으로_본다() {
		List<String> tokens = List.of("ok", "unregistered", "invalid-arg", "unavailable", "quota", "internal");
		BatchResponse response = batch(ok(), failed(MessagingErrorCode.UNREGISTERED, ErrorCode.NOT_FOUND),
			failed(MessagingErrorCode.INVALID_ARGUMENT, ErrorCode.INVALID_ARGUMENT),
			failed(MessagingErrorCode.UNAVAILABLE, ErrorCode.UNAVAILABLE),
			failed(MessagingErrorCode.QUOTA_EXCEEDED, ErrorCode.RESOURCE_EXHAUSTED),
			failed(MessagingErrorCode.INTERNAL, ErrorCode.INTERNAL));

		PushResult result = FirebasePushSender.toResult(tokens, response);

		assertThat(result.successCount()).isEqualTo(1);
		assertThat(result.failureCount()).isEqualTo(5);
		// 서버 오류·할당량 초과 같은 일시적 실패는 토큰이 멀쩡하므로 지우지 않는다
		assertThat(result.invalidTokens()).containsExactly("unregistered", "invalid-arg");
	}

	@Test
	void 응답을_기다리다_끊긴_실패만_보냈는지_알_수_없는_것으로_센다() {
		List<String> tokens = List.of("timeout", "unknown-io", "server-error", "http-503", "dns", "quota", "auth",
			"invalid-arg", "unregistered");
		BatchResponse response = batch(
			failed(null, ErrorCode.DEADLINE_EXCEEDED),
			failed(null, ErrorCode.UNKNOWN),
			failed(MessagingErrorCode.INTERNAL, ErrorCode.INTERNAL),
			// HTTP 503: 서버가 제때 처리하지 못했다고 답했을 뿐 처리 여부는 알 수 없다
			failed(exception(MessagingErrorCode.UNAVAILABLE, ErrorCode.UNAVAILABLE, true)),
			// DNS·경로 오류: HTTP 응답이 없고 요청이 나가기 전에 실패했다
			failed(MessagingErrorCode.UNAVAILABLE, ErrorCode.UNAVAILABLE),
			failed(MessagingErrorCode.QUOTA_EXCEEDED, ErrorCode.RESOURCE_EXHAUSTED),
			failed(MessagingErrorCode.THIRD_PARTY_AUTH_ERROR, ErrorCode.UNAUTHENTICATED),
			failed(MessagingErrorCode.INVALID_ARGUMENT, ErrorCode.INVALID_ARGUMENT),
			failed(MessagingErrorCode.UNREGISTERED, ErrorCode.NOT_FOUND));

		PushResult result = FirebasePushSender.toResult(tokens, response);

		// 타임아웃·그 밖의 IO 오류·서버 오류(500)·HTTP 503은 FCM이 이미 처리했을 수 있다. 요청이 나가기 전의 DNS 오류·할당량·
		// 인증·인자·미등록은 확정 실패다
		assertThat(result.failureCount()).isEqualTo(9);
		assertThat(result.uncertainCount()).isEqualTo(4);
	}

	@Test
	void 오류_코드가_없는_실패는_지우지_않고_불명확으로_본다() {
		SendResponse noCode = failed(null, null);

		PushResult result = FirebasePushSender.toResult(List.of("t"), batch(noCode));

		assertThat(result.failureCount()).isEqualTo(1);
		assertThat(result.invalidTokens()).isEmpty();
		assertThat(result.uncertainCount()).isEqualTo(1);
	}

	@Test
	void 응답_수가_토큰_수보다_적으면_받지_못한_토큰은_실패로_세고_불명확으로_본다() {
		PushResult result = FirebasePushSender.toResult(List.of("a", "b", "c"), batch(ok()));

		assertThat(result.successCount()).isEqualTo(1);
		assertThat(result.failureCount()).isEqualTo(2);
		assertThat(result.uncertainCount()).isEqualTo(2);
		assertThat(result.invalidTokens()).isEmpty();
	}

	@Test
	void FCM_호출이_알_수_없는_예외로_실패하면_모두_불명확으로_돌려주고_토큰은_지우지_않는다() throws Exception {
		FirebaseMessaging messaging = mock(FirebaseMessaging.class);
		when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenThrow(new IllegalStateException("network"));
		FirebasePushSender sender = new FirebasePushSender(messaging);

		PushResult result = sender.send(List.of("a", "b"), new PushMessage("제목", "본문", Map.of("type", "X")));

		assertThat(result).isEqualTo(PushResult.allUncertain(2));
		assertThat(result.invalidTokens()).isEmpty();
	}

	@Test
	void FCM_호출이_응답_대기_중_끊기거나_503이면_불명확_요청_전_DNS나_인증_오류면_확정_실패로_돌려준다() throws Exception {
		FirebaseMessaging messaging = mock(FirebaseMessaging.class);
		FirebasePushSender sender = new FirebasePushSender(messaging);
		PushMessage message = new PushMessage("제목", "본문", Map.of());

		FirebaseMessagingException timeout = exception(null, ErrorCode.DEADLINE_EXCEEDED);
		doThrow(timeout).when(messaging).sendEachForMulticast(any(MulticastMessage.class));
		assertThat(sender.send(List.of("a", "b"), message)).isEqualTo(PushResult.allUncertain(2));

		// 같은 mock을 다시 스텁하므로 when(...) 대신 doThrow를 쓴다(이전 스텁이 스텁 설정 중에 던져지지 않게)
		// HTTP 503 응답이 있으면 처리 여부를 알 수 없다
		FirebaseMessagingException unavailable503 = exception(MessagingErrorCode.UNAVAILABLE, ErrorCode.UNAVAILABLE,
			true);
		doThrow(unavailable503).when(messaging).sendEachForMulticast(any(MulticastMessage.class));
		assertThat(sender.send(List.of("a", "b"), message)).isEqualTo(PushResult.allUncertain(2));

		// HTTP 응답이 없는 UNAVAILABLE(DNS·경로 오류)은 요청이 나가기 전에 실패한 것이라 확정 실패다
		FirebaseMessagingException dns = exception(null, ErrorCode.UNAVAILABLE);
		doThrow(dns).when(messaging).sendEachForMulticast(any(MulticastMessage.class));
		assertThat(sender.send(List.of("a", "b"), message)).isEqualTo(PushResult.allFailed(2));

		FirebaseMessagingException auth = exception(MessagingErrorCode.THIRD_PARTY_AUTH_ERROR,
			ErrorCode.UNAUTHENTICATED);
		doThrow(auth).when(messaging).sendEachForMulticast(any(MulticastMessage.class));
		assertThat(sender.send(List.of("a", "b"), message)).isEqualTo(PushResult.allFailed(2));
	}

	@Test
	void 토큰이_없으면_FCM을_부르지_않는다() {
		FirebaseMessaging messaging = mock(FirebaseMessaging.class);
		FirebasePushSender sender = new FirebasePushSender(messaging);

		PushResult result = sender.send(List.of(), new PushMessage("제목", "본문", Map.of()));

		assertThat(result).isEqualTo(new PushResult(0, 0, List.of()));
		org.mockito.Mockito.verifyNoInteractions(messaging);
	}
}
