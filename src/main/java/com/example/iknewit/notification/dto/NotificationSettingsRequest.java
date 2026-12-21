package com.example.iknewit.notification.dto;

import java.time.LocalTime;

/**
 * 알림 설정 변경. 값이 있는 항목만 바꾼다(둘 다 없으면 아무것도 바꾸지 않는다).
 */
public record NotificationSettingsRequest(
	Boolean enabled,

	// "09:00" 형식, 사용자 타임존 기준 알림 시각. 초는 버린다
	LocalTime notifyAt
) {
}
