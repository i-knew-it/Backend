package com.example.iknewit.notification;

/**
 * 지금 알림을 보낼 차례인 사용자(알림 대상 조회의 결과). timezone은 사용자의 IANA 타임존이다.
 */
public interface NotificationTarget {

	String getUserId();

	String getTimezone();
}
