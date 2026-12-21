package com.example.iknewit.chat;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 자유 채팅 설정. dailyLimit은 사용자당 하루에 AI를 부를 수 있는 횟수(사용자 타임존 기준 날짜)이고, 0 이하이면 한도를 끈다.
 * 로컬 개발이나 테스트에서 한도 없이 쓰려면 환경변수 CHAT_FREE_DAILY_LIMIT=0으로 끈다.
 */
@ConfigurationProperties(prefix = "chat.free")
public record FreeChatProperties(@DefaultValue("30") int dailyLimit) {

	public boolean limitEnabled() {
		return dailyLimit > 0;
	}
}
