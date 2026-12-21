package com.example.iknewit.group;

/** 그룹이 그 주 순위에 들었는지, 빠졌다면 왜인지. */
public enum GroupRankingStatus {
	/** 순위에 듦 */
	RANKED,
	/** 활동 중인 멤버가 3명 미만 */
	NOT_ENOUGH_MEMBERS,
	/** 방장이 순위 참여를 끔 */
	RANKING_DISABLED,
	/** 그 주의 기록이 없음 (지난주 확정 뒤에 만든 그룹 등, 응답에만 쓰고 저장하지 않는다) */
	NO_RECORD
}
