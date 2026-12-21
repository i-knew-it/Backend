package com.example.iknewit.group.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 출석판. today는 그룹 활동의 기준 날짜(한국 시간). members는 방장 먼저, 그다음 가입 순.
 */
public record GroupAttendanceResponse(String groupId, LocalDate today, GroupStreakResponse groupStreak,
	List<AttendanceMemberResponse> members) {

	/**
	 * 그룹 스트릭. current는 멤버 절반 이상(올림)이 학습한 날이 오늘(아직 못 채웠으면 어제)까지 며칠 연속인지,
	 * todayLearned/todayRequired는 오늘 학습한 멤버 수/채워야 하는 수.
	 */
	public record GroupStreakResponse(int current, int todayLearned, int todayRequired, boolean todayAchieved) {
	}

	/**
	 * learnedToday는 한국 시간 오늘 학습을 완료했는지, currentStreak은 그 멤버의 개인 스트릭(개인 타임존 기준, /users/me와 같은 값),
	 * pokedByMeToday는 내가 오늘 이 멤버를 찔렀는지(나 자신은 false).
	 */
	public record AttendanceMemberResponse(String userId, String nickname, String profileImageUrl, String role,
		boolean learnedToday, int currentStreak, boolean pokedByMeToday) {
	}
}
