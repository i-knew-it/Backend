package com.example.iknewit.notification;

import com.example.iknewit.notification.NotificationDispatcher.Result;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import jakarta.annotation.PreDestroy;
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
	// 알림 순회 전용 스레드. 공용 스케줄러 스레드(1개)에서 돌리면 FCM 호출이 걸리는 동안 피드백·노트 복구와 이탈 자동 완료가
	// 모두 밀린다. 스프링 빈으로 등록하지 않는다(Executor 빈이 있으면 Boot가 기본 작업 실행기를 만들지 않아 @Async가 이 풀을 쓰게 된다)
	private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "notification-dispatch");
		thread.setDaemon(true);
		return thread;
	});
	// 이전 순회가 끝나지 않았으면 이번 주기는 건너뛴다(겹쳐 돌면 같은 대상을 중복 처리한다)
	private final AtomicBoolean running = new AtomicBoolean(false);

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
		if (!running.compareAndSet(false, true)) {
			return;
		}
		try {
			executor.execute(() -> {
				try {
					run(Instant::now);
				} catch (RuntimeException e) {
					log.error("알림 순회에 실패했습니다: error={}", e.getClass().getSimpleName());
				} finally {
					running.set(false);
				}
			});
		} catch (RuntimeException e) {
			// 종료 중 등으로 제출하지 못하면 다음 주기에 다시 시도할 수 있게 표시를 푼다
			running.set(false);
		}
	}

	@PreDestroy
	void shutdown() {
		executor.shutdownNow();
	}

	private boolean stopRequested() {
		if (Thread.currentThread().isInterrupted()) {
			log.warn("종료가 시작되어 알림 순회를 중단합니다.");
			return true;
		}
		return false;
	}

	/**
	 * 고정한 기준 시각의 알림 대상에게 보낸다. 시각을 받는 이유는 테스트에서 기준 시점을 고정하기 위해서다.
	 */
	public int run(Instant now) {
		return run(() -> now);
	}

	/**
	 * 알림 대상에게 보내고, 실제로 보낸(한 기기 이상 성공한) 사용자 수를 돌려준다. 시각은 페이지를 읽을 때와 사용자 한 명을
	 * 처리할 때마다 새로 얻는다. 한 주기가 길어지면(앞 사용자들의 FCM 호출이 걸리면) 주기 시작 시각은 어느새 옛 시각이라
	 * 윈도우가 이미 지났거나 날짜가 넘어갔는데도 보내거나 발송 날짜(선점 키)를 옛 날짜로 만들 수 있기 때문이다.
	 */
	public int run(Supplier<Instant> clock) {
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
			if (stopRequested()) {
				break;
			}
			List<NotificationTarget> targets = settingRepository.findDue(clock.get(), windowSeconds, cursor, pageSize);
			for (NotificationTarget target : targets) {
				// 종료가 시작되면(shutdownNow가 워커를 인터럽트한다) 새 선점을 하지 않는다. 계속하면 남은 사용자마다 선점한 뒤
				// 발송이 즉시 중단되어 불명확으로 남고, 그 사용자들의 그날 알림이 사라진다. 이미 시작된 요청이 불명확하면 그
				// 선점은 그대로 유지한다
				if (stopRequested()) {
					break;
				}
				try {
					// 대상 조회는 스냅샷이라 앞 사용자들의 발송이 걸린 사이 답변하거나 알림을 껐을 수 있다. 보내기 직전에 현재
					// 시각으로 다시 확인하고, 같은 시각을 질문 확보와 발송 날짜 계산에도 쓴다(날짜가 서로 어긋나지 않게)
					Instant current = clock.get();
					if (!settingRepository.isStillDue(target.getUserId(), current, windowSeconds)) {
						continue;
					}
					if (dispatcher.dispatch(target.getUserId(), target.getTimezone(), current) == Result.SENT) {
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
