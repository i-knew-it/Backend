package com.example.iknewit.notification.dto;

import com.example.iknewit.notification.UserNotificationSetting;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalTime;

public record NotificationSettingsResponse(
	boolean enabled,

	@JsonFormat(pattern = "HH:mm")
	LocalTime notifyAt
) {

	public static NotificationSettingsResponse of(UserNotificationSetting setting) {
		return new NotificationSettingsResponse(setting.isEnabled(), setting.getNotifyAt());
	}
}
