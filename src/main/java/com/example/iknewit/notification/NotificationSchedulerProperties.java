package com.example.iknewit.notification;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 알림 스케줄러 설정. catchUpWindow는 알림 시각부터 이 시간 안이면 아직 안 보낸 사용자를 대상으로 보는 구간이고,
 * batchSize는 대상을 한 번에 읽는 페이지 크기다(한 주기에 모든 대상을 페이지 단위로 처리한다). 실행 주기(notification.scheduler.interval)는 @Scheduled가 직접 읽는다.
 */
@ConfigurationProperties(prefix = "notification.scheduler")
public record NotificationSchedulerProperties(
	@DefaultValue("PT30M") Duration catchUpWindow,
	@DefaultValue("200") int batchSize) {

	public NotificationSchedulerProperties {
		// 쿼리에는 초 단위로 넘기므로(toSeconds) 1초 미만이면 0초가 되어 조건이 항상 거짓이 되고 알림이 조용히 멈춘다
		if (catchUpWindow == null || catchUpWindow.compareTo(Duration.ofSeconds(1)) < 0) {
			throw new IllegalStateException("notification.scheduler.catch-up-window는 1초 이상이어야 합니다.");
		}
		if (batchSize <= 0) {
			throw new IllegalStateException("notification.scheduler.batch-size는 양수여야 합니다.");
		}
	}
}
