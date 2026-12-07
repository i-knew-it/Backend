package com.example.iknewit.notification;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import com.google.firebase.messaging.SendResponse;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * FCM(Firebase Admin SDK)으로 보내는 {@link PushSender}. 토큰 값과 알림 내용은 로그에 남기지 않는다.
 */
public class FirebasePushSender implements PushSender {

	private static final Logger log = LoggerFactory.getLogger(FirebasePushSender.class);

	private final FirebaseMessaging messaging;

	public FirebasePushSender(FirebaseMessaging messaging) {
		this.messaging = messaging;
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
		MulticastMessage multicast = MulticastMessage.builder()
			.addAllTokens(tokens)
			.setNotification(Notification.builder().setTitle(message.title()).setBody(message.body()).build())
			.putAllData(message.data())
			.build();
		try {
			return toResult(tokens, messaging.sendEachForMulticast(multicast));
		} catch (FirebaseMessagingException | RuntimeException e) {
			// 네트워크·인증 등으로 호출 자체가 실패했다. 토큰이 잘못된 것은 아니므로 토큰은 지우지 않는다
			log.warn("FCM 호출이 실패했습니다: {}", e.getClass().getSimpleName());
			return PushResult.allFailed(tokens.size());
		}
	}

	/**
	 * 토큰별 응답을 결과로 바꾼다. 토큰이 만료·등록 해제(UNREGISTERED)됐거나 형식이 틀린(INVALID_ARGUMENT) 경우만 지울
	 * 토큰으로 본다. 서버 오류·할당량 초과 같은 일시적 실패에는 토큰이 멀쩡하므로 지우지 않는다.
	 */
	static PushResult toResult(List<String> tokens, BatchResponse response) {
		List<SendResponse> responses = response.getResponses();
		int success = 0;
		int failure = 0;
		List<String> invalid = new ArrayList<>();
		for (int i = 0; i < tokens.size(); i++) {
			// 응답 수가 토큰 수와 다르면 받지 못한 토큰은 실패로 센다
			SendResponse sendResponse = i < responses.size() ? responses.get(i) : null;
			if (sendResponse != null && sendResponse.isSuccessful()) {
				success++;
				continue;
			}
			failure++;
			if (sendResponse != null && sendResponse.getException() != null && isInvalidToken(
				sendResponse.getException().getMessagingErrorCode())) {
				invalid.add(tokens.get(i));
			}
		}
		return new PushResult(success, failure, invalid);
	}

	private static boolean isInvalidToken(MessagingErrorCode code) {
		return code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT;
	}
}
