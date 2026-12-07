package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.iknewit.notification.PushSender.PushMessage;
import com.example.iknewit.notification.PushSender.PushResult;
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

	private static SendResponse failed(MessagingErrorCode code) {
		FirebaseMessagingException exception = mock(FirebaseMessagingException.class);
		when(exception.getMessagingErrorCode()).thenReturn(code);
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
		BatchResponse response = batch(ok(), failed(MessagingErrorCode.UNREGISTERED),
			failed(MessagingErrorCode.INVALID_ARGUMENT), failed(MessagingErrorCode.UNAVAILABLE),
			failed(MessagingErrorCode.QUOTA_EXCEEDED), failed(MessagingErrorCode.INTERNAL));

		PushResult result = FirebasePushSender.toResult(tokens, response);

		assertThat(result.successCount()).isEqualTo(1);
		assertThat(result.failureCount()).isEqualTo(5);
		// 서버 오류·할당량 초과 같은 일시적 실패는 토큰이 멀쩡하므로 지우지 않는다
		assertThat(result.invalidTokens()).containsExactly("unregistered", "invalid-arg");
	}

	@Test
	void 오류_코드가_없는_실패는_지우지_않는다() {
		SendResponse noCode = failed(null);

		PushResult result = FirebasePushSender.toResult(List.of("t"), batch(noCode));

		assertThat(result.failureCount()).isEqualTo(1);
		assertThat(result.invalidTokens()).isEmpty();
	}

	@Test
	void 응답_수가_토큰_수보다_적으면_받지_못한_토큰은_실패로_센다() {
		PushResult result = FirebasePushSender.toResult(List.of("a", "b", "c"), batch(ok()));

		assertThat(result.successCount()).isEqualTo(1);
		assertThat(result.failureCount()).isEqualTo(2);
		assertThat(result.invalidTokens()).isEmpty();
	}

	@Test
	void FCM_호출이_예외로_실패하면_모두_실패로_돌려주고_토큰은_지우지_않는다() throws Exception {
		FirebaseMessaging messaging = mock(FirebaseMessaging.class);
		when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenThrow(new IllegalStateException("network"));
		FirebasePushSender sender = new FirebasePushSender(messaging);

		PushResult result = sender.send(List.of("a", "b"), new PushMessage("제목", "본문", Map.of("type", "X")));

		assertThat(result).isEqualTo(PushResult.allFailed(2));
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
