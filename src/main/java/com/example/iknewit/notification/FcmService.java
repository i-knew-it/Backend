package com.example.iknewit.notification;

import com.example.iknewit.notification.PushSender.PushMessage;
import com.example.iknewit.notification.PushSender.PushResult;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 사용자의 모든 기기(토큰)에 푸시를 보낸다. 외부 호출이라 트랜잭션 안에서 부르지 않는다(AI 호출과 같은 방식): 토큰 조회와
 * 삭제는 각자 짧은 트랜잭션이고 발송은 그 밖이다. 사용자당 토큰은 등록 단계에서 5개로 제한되고, 한 번에 보내는 수의
 * 상한(FCM 멀티캐스트 한도 500)은 방어용이다. 토큰 값과 알림 내용은 로그에 남기지 않는다.
 */
@Service
public class FcmService {

	private static final Logger log = LoggerFactory.getLogger(FcmService.class);

	// FCM 멀티캐스트 한 번에 보낼 수 있는 토큰 수
	static final int MAX_TOKENS_PER_SEND = 500;

	private final UserFcmTokenRepository tokenRepository;
	private final PushSender pushSender;

	public FcmService(UserFcmTokenRepository tokenRepository, PushSender pushSender) {
		this.tokenRepository = tokenRepository;
		this.pushSender = pushSender;
	}

	/**
	 * 발송 결과. tokenCount가 0이면 보낼 기기가 없었던 것이고, removedTokenCount는 만료·미등록으로 지운 토큰 수다.
	 */
	public record SendOutcome(int tokenCount, int successCount, int failureCount, int removedTokenCount) {
	}

	public SendOutcome sendToUser(String userId, String title, String body, Map<String, String> data) {
		List<String> tokens = tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(userId).stream()
			.map(UserFcmToken::getToken)
			.limit(MAX_TOKENS_PER_SEND)
			.toList();
		if (tokens.isEmpty()) {
			return new SendOutcome(0, 0, 0, 0);
		}

		PushResult result = pushSender.send(tokens, new PushMessage(title, body, data));

		// 만료·미등록 토큰은 더 쓸 수 없으니 지운다. 일시적 실패(서버 오류 등)의 토큰은 그대로 둔다
		int removed = result.invalidTokens().isEmpty() ? 0 : tokenRepository.deleteByTokens(result.invalidTokens());
		log.info("FCM 발송: 토큰 {}개, 성공 {}건, 실패 {}건, 삭제한 토큰 {}개", tokens.size(), result.successCount(),
			result.failureCount(), removed);
		return new SendOutcome(tokens.size(), result.successCount(), result.failureCount(), removed);
	}
}
