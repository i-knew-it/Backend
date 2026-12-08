package com.example.iknewit.notification;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 알림 스케줄러 설정. catchUpWindow는 알림 시각부터 이 시간 안이면 아직 안 보낸 사용자를 대상으로 보는 구간이고,
 * batchSize는 대상을 한 번에 읽는 페이지 크기다(한 주기에 모든 대상을 페이지 단위로 처리한다). 실행 주기(notification.scheduler.interval)는 @Scheduled가 직접 읽는다.
 * catchUpWindow는 실행 주기와 한 번의 순회 시간을 합친 것보다 충분히 길어야 한다(기본 30분 대 1분). 짧으면 주기 사이에 윈도우가
 * 지나 알림을 놓치므로, 둘을 바꿀 때 함께 확인한다(주기는 이 레코드가 모르는 @Scheduled 속성이라 기동 시 검증하지 않는다).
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
