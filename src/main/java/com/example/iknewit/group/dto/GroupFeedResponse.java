package com.example.iknewit.group.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 활동 피드 한 페이지. nextCursor는 마지막 항목의 feedId(마지막 페이지면 null). */
public record GroupFeedResponse(List<FeedItemResponse> items, String nextCursor) {

	/**
	 * 소식 하나. actor는 그룹 스트릭·지난주 순위 소식이면 null, conceptTag는 학습 완료 소식만, streak는 스트릭 달성 소식만,
	 * rank는 지난주 순위 소식(WEEKLY_RANK)만 값이 있다. reactions는 CLAP·FIRE·MUSCLE 수(없으면 0), myReactions는 내가 누른 종류.
	 */
	public record FeedItemResponse(String feedId, String type, ActorResponse actor, String conceptTag, Integer streak,
		Integer rank, Instant createdAt, Map<String, Integer> reactions, List<String> myReactions) {
	}

	public record ActorResponse(String userId, String nickname, String profileImageUrl) {
	}

	/** 리액션을 켜거나 끈 뒤의 그 소식 리액션 상태. */
	public record ReactionResponse(String feedId, Map<String, Integer> reactions, List<String> myReactions) {
	}
}
