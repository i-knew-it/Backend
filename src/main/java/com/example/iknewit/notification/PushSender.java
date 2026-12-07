package com.example.iknewit.notification;

import java.util.List;
import java.util.Map;

/**
 * 푸시 알림 발송 제공자(현재 구현은 FCM). 소비자({@link FcmService})는 이 인터페이스를 타입으로 주입받는다.
 * 제공자를 바꾸거나 테스트에서 가짜로 바꿔도 발송 흐름은 그대로다.
 */
public interface PushSender {

	/**
	 * 발송할 수 있는 상태인지. 서비스 계정이 설정되지 않아 꺼져 있으면 false이고, 이때는 알림 대상을 찾지도 않는다
	 * (발송 이력만 남기고 실제로는 보내지 않으면 그날 알림이 사라진다).
	 */
	boolean isEnabled();

	/**
	 * 토큰 전체에 같은 메시지를 보낸다. 호출 실패를 예외로 던지지 않고 토큰별 결과로 돌려준다.
	 */
	PushResult send(List<String> tokens, PushMessage message);

	record PushMessage(String title, String body, Map<String, String> data) {
	}

	/**
	 * 발송 결과. failureCount는 invalidTokens를 포함한 모든 실패 수이고, invalidTokens는 더 이상 쓸 수 없는 토큰
	 * (만료·등록 해제·형식 오류)이라 지워야 하는 것들이다.
	 */
	record PushResult(int successCount, int failureCount, List<String> invalidTokens) {

		public static PushResult allFailed(int tokenCount) {
			return new PushResult(0, tokenCount, List.of());
		}
	}
}
