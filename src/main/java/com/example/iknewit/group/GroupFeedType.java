package com.example.iknewit.group;

/** 활동 피드 소식 종류. 모두 서버가 만든다. */
public enum GroupFeedType {
	/** 학습 완료 (분야 표시) */
	LEARNED,
	/** 개인 스트릭 달성 (3·7·14·30·50·100일) */
	STREAK_MILESTONE,
	/** 그룹 스트릭 달성 (3·7·14·30·50·100일, 그룹·날짜당 한 번) */
	GROUP_STREAK_MILESTONE,
	/** 지난주 그룹 순위 10위 안 (주마다 한 번, 순위가 확정될 때) */
	WEEKLY_RANK
}
