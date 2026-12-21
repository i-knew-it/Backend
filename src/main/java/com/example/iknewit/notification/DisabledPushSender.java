package com.example.iknewit.notification;

import java.util.List;

/**
 * 서비스 계정이 설정되지 않았을 때(로컬 개발·테스트) 쓰는 {@link PushSender}. 아무것도 보내지 않고, 스케줄러는
 * {@link #isEnabled()}가 false인 동안 알림 대상을 찾지도 않는다.
 */
public class DisabledPushSender implements PushSender {

	@Override
	public boolean isEnabled() {
		return false;
	}

	@Override
	public PushResult send(List<String> tokens, PushMessage message) {
		throw new IllegalStateException("푸시 알림 발송이 꺼져 있습니다(firebase.credentials-path 미설정).");
	}
}
