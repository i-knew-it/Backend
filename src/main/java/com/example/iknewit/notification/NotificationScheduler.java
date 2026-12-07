package com.example.iknewit.notification;

import com.example.iknewit.notification.NotificationDispatcher.Result;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 알림 시각이 된 사용자에게 오늘의 질문 알림을 보낸다(기본 1분 주기). 대상 조회는 사용자 타임존 기준이고, 한 사용자의
 * 실패는 다른 사용자에게 영향을 주지 않는다. 푸시 발송이 꺼져 있으면(서비스 계정 미설정) 대상을 찾지도 않는다.
 */
@Component
public class NotificationScheduler {

	private static final Logger log = LoggerFactory.getLogger(NotificationScheduler.class);

	private final UserNotificationSettingRepository settingRepository;
	private final NotificationDispatcher dispatcher;
	private final PushSender pushSender;
	private final NotificationSchedulerProperties properties;

	public NotificationScheduler(UserNotificationSettingRepository settingRepository,
		NotificationDispatcher dispatcher, PushSender pushSender, NotificationSchedulerProperties properties) {
		this.settingRepository = settingRepository;
		this.dispatcher = dispatcher;
		this.pushSender = pushSender;
		this.properties = properties;
	}

	// 테스트 JVM은 주기를 아주 길게 줘서 주기 작업이 테스트 도중 같은 DB를 건드리지 않게 한다(build.gradle)
	@Scheduled(fixedDelayString = "${notification.scheduler.interval:PT1M}",
		initialDelayString = "${notification.scheduler.interval:PT1M}")
	public void sendDueNotifications() {
		run(Instant.now());
	}

	/**
	 * 기준 시각의 알림 대상에게 보내고, 실제로 보낸(한 기기 이상 성공한) 사용자 수를 돌려준다. 시각을 받는 이유는
	 * 테스트에서 기준 시점을 고정하기 위해서다.
	 */
	public int run(Instant now) {
		if (!pushSender.isEnabled()) {
			return 0;
		}
		int pageSize = properties.batchSize();
		long windowSeconds = properties.catchUpWindow().toSeconds();
		int handled = 0;
		int sent = 0;
		// user_id 커서로 페이지를 넘기며 대상을 끝까지 처리한다. 앞쪽에 실패하거나 건너뛴 사용자가 쌓여도(그들은 다음 주기에
		// 다시 대상이 된다) 뒤의 사용자가 윈도우가 끝나도록 한 번도 시도되지 않는 일이 없다
		String cursor = "";
		while (true) {
			List<NotificationTarget> targets = settingRepository.findDue(now, windowSeconds, cursor, pageSize);
			for (NotificationTarget target : targets) {
				try {
					// 대상 조회는 스냅샷이라 앞 사용자들의 발송이 걸린 사이 답변하거나 알림을 껐을 수 있다. 보내기 직전에 다시 확인한다
					if (!settingRepository.isStillDue(target.getUserId(), now, windowSeconds)) {
						continue;
					}
					if (dispatcher.dispatch(target.getUserId(), target.getTimezone(), now) == Result.SENT) {
						sent++;
					}
				} catch (RuntimeException e) {
					// 한 사용자의 실패가 다음 사용자를 막지 않는다. 예외 메시지에는 토큰·내용이 섞일 수 있어 클래스만 남긴다
					log.error("알림 처리에 실패했습니다: userId={}, error={}", target.getUserId(), e.getClass().getSimpleName());
				}
			}
			handled += targets.size();
			if (targets.size() < pageSize) {
				break;
			}
			cursor = targets.get(targets.size() - 1).getUserId();
		}
		if (handled > 0) {
			log.info("알림 처리: 대상 {}명, 발송 {}명", handled, sent);
		}
		return sent;
	}
}
