package com.example.iknewit.group.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 그룹 간 주간 순위. week는 CURRENT(이번 주, 조회할 때 계산) 또는 LAST(지난주). asOf는 집계에 넣은 마지막 날(이번 주는 오늘,
 * 지난주는 일요일), finalized는 지난주 결과가 확정·저장됐는지(이번 주는 항상 false). items는 순위에 든 그룹의 상위 50개,
 * myGroups는 내 그룹 전부(순위 밖이거나 빠진 그룹 포함, 내 그룹 목록과 같은 순서).
 */
public record GroupRankingResponse(String week, LocalDate weekStart, LocalDate weekEnd, LocalDate asOf, boolean finalized,
	List<RankingItemResponse> items, List<MyGroupRankingResponse> myGroups) {

	/**
	 * 참여율 = 학습한 칸 / 전체 칸(소수 둘째 자리 반올림). 참여율이 같으면 rank가 같다(공동 순위).
	 * learnedSlots·totalSlots는 내가 멤버가 아닌 비공개 그룹이면 null이다.
	 */
	public record RankingItemResponse(int rank, String groupId, String name, String visibility, int memberCount,
		double participationRate, Integer learnedSlots, Integer totalSlots, boolean joined) {
	}

	/**
	 * 내 그룹 하나. status는 RANKED·NOT_ENOUGH_MEMBERS(멤버 3명 미만)·RANKING_DISABLED(순위 참여 꺼짐)·NO_RECORD(그 주 기록 없음).
	 * rank는 RANKED일 때만, 집계 값은 NO_RECORD가 아닐 때만 있다(순위에서 빠졌어도 우리 그룹의 참여율은 볼 수 있다).
	 */
	public record MyGroupRankingResponse(String groupId, String name, String status, Integer rank, Integer memberCount,
		Double participationRate, Integer learnedSlots, Integer totalSlots) {
	}
}
