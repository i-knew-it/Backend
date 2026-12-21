package com.example.iknewit.group;

import com.example.iknewit.notification.FcmService;
import com.example.iknewit.notification.PushSender;
import com.example.iknewit.notification.UserNotificationSetting;
import com.example.iknewit.notification.UserNotificationSettingRepository;
import com.example.iknewit.user.UserRepository;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 콕 찌르기 알림. 찌르기가 커밋된 뒤 비동기로 보낸다(FCM 호출이 트랜잭션·요청 응답을 붙잡지 않게).
 * 발송이 꺼져 있거나(서비스 계정 없음), 대상이 탈퇴했거나 알림을 꺼 두었으면 보내지 않는다. 실패해도 찌르기 기록은 그대로다
 * (하루 한 번 제한에 쓴 것이고, 다시 보내면 원치 않는 알림이 겹칠 수 있다).
 */
@Component
public class GroupPokeNotifier {

	private static final Logger log = LoggerFactory.getLogger(GroupPokeNotifier.class);

	static final String TITLE = "콕! 👉";

	private final PushSender pushSender;
	private final FcmService fcmService;
	private final UserNotificationSettingRepository settingRepository;
	private final UserRepository userRepository;

	public GroupPokeNotifier(PushSender pushSender, FcmService fcmService,
		UserNotificationSettingRepository settingRepository, UserRepository userRepository) {
		this.pushSender = pushSender;
		this.fcmService = fcmService;
		this.settingRepository = settingRepository;
		this.userRepository = userRepository;
	}

	@Async
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onPoked(GroupPoked event) {
		notify(event);
	}

	void notify(GroupPoked event) {
		try {
			if (!pushSender.isEnabled()
				|| userRepository.findByIdAndDeletedAtIsNull(event.targetUserId()).isEmpty()
				|| !settingRepository.findByUserId(event.targetUserId()).map(UserNotificationSetting::isEnabled)
				.orElse(false)) {
				return;
			}
			fcmService.sendToUser(event.targetUserId(), TITLE, body(event),
				Map.of("type", "GROUP_POKE", "groupId", event.groupId()));
		} catch (RuntimeException e) {
			log.error("콕 찌르기 알림 실패: groupId={}, error={}", event.groupId(), e.getClass().getSimpleName());
		}
	}

	static String body(GroupPoked event) {
		return event.senderNickname() + "님이 '" + event.groupName() + "'에서 콕 찔렀어요. 오늘의 질문을 풀어 볼까요?";
	}
}
