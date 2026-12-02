package com.example.iknewit.user.dto;

import com.example.iknewit.user.UserStreak;
import java.time.LocalDate;

/**
 * 연속 학습 응답.
 * - current: 지금 이어지고 있는 연속 일수. 마지막 학습일이 오늘이나 어제일 때만 값이 있고, 하루 넘게 쉬었으면 0이다
 *   (저장된 값은 건드리지 않고 보여 줄 때만 0으로 본다)
 * - longest: 최장 기록
 * - learnedToday: 오늘(사용자 타임존 기준) 학습을 완료했는지
 */
public record StreakResponse(int current, int longest, boolean learnedToday) {

	public static StreakResponse empty() {
		return new StreakResponse(0, 0, false);
	}

	public static StreakResponse of(UserStreak streak, LocalDate today) {
		LocalDate last = streak.getLastLearnedDate();
		boolean alive = last != null && !last.isBefore(today.minusDays(1));
		return new StreakResponse(alive ? streak.getCurrentStreak() : 0, streak.getLongestStreak(), today.equals(last));
	}
}
