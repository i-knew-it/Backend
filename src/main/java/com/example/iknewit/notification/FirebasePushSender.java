package com.example.iknewit.notification;

import com.google.firebase.ErrorCode;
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
		} catch (FirebaseMessagingException e) {
			// 호출 자체가 실패했다. 토큰이 잘못된 것은 아니므로 토큰은 지우지 않는다. 응답을 기다리다 끊긴 것이면 FCM이
			// 이미 처리했을 수 있어 확정 실패로 보지 않는다
			log.warn("FCM 호출이 실패했습니다: {}, code={}", e.getClass().getSimpleName(), e.getErrorCode());
			return isUncertain(e) ? PushResult.allUncertain(tokens.size())
				: PushResult.allFailed(tokens.size());
		} catch (RuntimeException e) {
			// 원인을 알 수 없는 예외는 보냈는지 알 수 없는 것으로 본다(중복 발송보다 안전한 쪽)
			log.warn("FCM 호출이 실패했습니다: {}", e.getClass().getSimpleName());
			return PushResult.allUncertain(tokens.size());
		}
	}

	/**
	 * 실패했지만 FCM이 요청을 이미 처리했을 수 있는가. SDK 9.12.0은 응답을 기다리다 끊기면 DEADLINE_EXCEEDED(읽기
	 * 타임아웃)·UNKNOWN(그 밖의 IO 오류, 응답 해석 실패), HTTP 500은 INTERNAL로 돌려주므로 이들은 불명확하다.
	 * UNAVAILABLE은 두 경우에 쓰인다: HTTP 503 응답(서버가 제때 처리하지 못했다고 답한 것이라 처리 여부를 알 수 없다)과 DNS·경로
	 * 오류(요청이 나가기 전에 실패했다). 둘은 HTTP 응답이 있는지로 구별한다(응답이 있으면 불명확, 없으면 확정 실패).
	 * 인증·할당량·인자 오류는 FCM이 받아들이지 않은 것이라 확정 실패다. 코드를 알 수 없으면 불명확으로 본다.
	 * (503을 불명확으로 보면 FCM 장애·과부하 시간대의 알림은 그날 다시 보내지 않는다: 중복 발송을 막는 쪽을 택한 것이다)
	 */
	static boolean isUncertain(FirebaseMessagingException e) {
		ErrorCode code = e.getErrorCode();
		if (code == null) {
			return true;
		}
		return switch (code) {
			case UNKNOWN, INTERNAL, DEADLINE_EXCEEDED, DATA_LOSS, CANCELLED, ABORTED -> true;
			case UNAVAILABLE -> e.getHttpResponse() != null;
			default -> false;
		};
	}

	/**
	 * 토큰별 응답을 결과로 바꾼다. 토큰이 만료·등록 해제(UNREGISTERED)됐거나 형식이 틀린(INVALID_ARGUMENT) 경우만 지울
	 * 토큰으로 본다. 서버 오류·할당량 초과 같은 일시적 실패에는 토큰이 멀쩡하므로 지우지 않는다.
	 */
	static PushResult toResult(List<String> tokens, BatchResponse response) {
		List<SendResponse> responses = response.getResponses();
		int success = 0;
		int failure = 0;
		int uncertain = 0;
		List<String> invalid = new ArrayList<>();
		for (int i = 0; i < tokens.size(); i++) {
			// 응답 수가 토큰 수와 다르면 받지 못한 토큰은 실패로 세고, 보냈는지 알 수 없는 것으로 본다
			SendResponse sendResponse = i < responses.size() ? responses.get(i) : null;
			if (sendResponse != null && sendResponse.isSuccessful()) {
				success++;
				continue;
			}
			failure++;
			FirebaseMessagingException exception = sendResponse == null ? null : sendResponse.getException();
			if (exception != null && isInvalidToken(exception.getMessagingErrorCode())) {
				invalid.add(tokens.get(i));
			} else if (exception == null || isUncertain(exception)) {
				uncertain++;
			}
		}
		return new PushResult(success, failure, invalid, uncertain);
	}

	private static boolean isInvalidToken(MessagingErrorCode code) {
		return code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT;
	}
}
