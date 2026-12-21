package com.example.iknewit.group;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** 활동 피드·리액션 저장과 조회. 소식은 서버가 만들고 수정하지 않으므로 엔티티 없이 SQL로 다룬다. */
@Repository
public class GroupFeedRepository {

	/** 피드 한 줄. userId·nickname·profileImageKey는 그룹 스트릭·지난주 순위 소식이면 null이다. */
	public record FeedRow(String id, String type, String userId, String nickname, String profileImageKey,
		String conceptTag, Integer streak, Integer rank, Instant createdAt) {
	}

	private final NamedParameterJdbcTemplate jdbc;

	public GroupFeedRepository(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String groupId, String userId, GroupFeedType type, String conceptTag, Integer streak,
		LocalDate feedDate) {
		jdbc.update("insert into group_feed_items (id, group_id, user_id, type, concept_tag, streak, feed_date, created_at) "
				+ "values (:id, :groupId, :userId, :type, :conceptTag, :streak, :feedDate, now())",
			params(id, groupId, userId, type, conceptTag, streak, feedDate));
	}

	/** 그룹 스트릭 소식은 그룹·날짜당 하나. 이미 있으면 아무것도 하지 않는다. */
	public boolean insertGroupStreak(String id, String groupId, int streak, LocalDate feedDate) {
		return jdbc.update("insert into group_feed_items (id, group_id, user_id, type, concept_tag, streak, feed_date, created_at) "
				+ "values (:id, :groupId, null, :type, null, :streak, :feedDate, now()) "
				+ "on conflict (group_id, feed_date) where type = 'GROUP_STREAK_MILESTONE' do nothing",
			params(id, groupId, null, GroupFeedType.GROUP_STREAK_MILESTONE, null, streak, feedDate)) == 1;
	}

	/** 지난주 순위 소식은 그룹·날짜(순위를 확정한 주의 다음 월요일)당 하나. 이미 있으면 아무것도 하지 않는다. */
	public boolean insertWeeklyRank(String id, String groupId, int rank, LocalDate feedDate) {
		return jdbc.update("insert into group_feed_items (id, group_id, user_id, type, rank, feed_date, created_at) "
				+ "values (:id, :groupId, null, :type, :rank, :feedDate, now()) "
				+ "on conflict (group_id, feed_date) where type = 'WEEKLY_RANK' do nothing",
			params(id, groupId, null, GroupFeedType.WEEKLY_RANK, null, null, feedDate).addValue("rank", rank)) == 1;
	}

	private static MapSqlParameterSource params(String id, String groupId, String userId, GroupFeedType type,
		String conceptTag, Integer streak, LocalDate feedDate) {
		return new MapSqlParameterSource().addValue("id", id).addValue("groupId", groupId).addValue("userId", userId)
			.addValue("type", type.name()).addValue("conceptTag", conceptTag).addValue("streak", streak)
			.addValue("feedDate", Date.valueOf(feedDate));
	}

	/**
	 * 그룹 피드 최신순(id 내림차순) 키셋. 탈퇴 유예 중인 사용자의 소식은 빼고(멤버 목록과 같은 규칙, 복구하면 다시 보인다),
	 * 그룹을 나간 멤버의 지난 소식은 남긴다.
	 */
	public List<FeedRow> findPage(String groupId, String afterId, int limit) {
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("groupId", groupId).addValue("limit", limit);
		StringBuilder sql = new StringBuilder(
			"select f.id, f.type, f.user_id, u.nickname, u.profile_image_key, f.concept_tag, f.streak, f.rank, f.created_at "
				+ "from group_feed_items f left join users u on u.id = f.user_id "
				+ "where f.group_id = :groupId and (f.user_id is null or u.deleted_at is null) ");
		if (afterId != null) {
			sql.append("and f.id < :afterId ");
			params.addValue("afterId", afterId);
		}
		sql.append("order by f.id desc limit :limit");
		return jdbc.query(sql.toString(), params, (rs, i) -> new FeedRow(rs.getString("id"), rs.getString("type"),
			rs.getString("user_id"), rs.getString("nickname"), rs.getString("profile_image_key"),
			rs.getString("concept_tag"), (Integer) rs.getObject("streak"), (Integer) rs.getObject("rank"),
			rs.getTimestamp("created_at").toInstant()));
	}

	/** 소식별 리액션 상태: 종류별 수(탈퇴 유예 중인 사용자 제외)와 내가 누른 종류. 한 SQL이라 둘이 같은 시점이다. */
	public record ReactionState(Map<String, Integer> counts, List<String> mine) {
	}

	/**
	 * 이 그룹의 소식이면 그 행에 FOR KEY SHARE를 걸고 true. 리액션 INSERT(외래키 검사)와 같은 강도의 잠금이라 다른 리액션과는
	 * 서로 막지 않고 소식 삭제(30일 정리)와만 직렬화된다.
	 */
	public boolean lockInGroup(String feedId, String groupId) {
		return !jdbc.queryForList("select 1 from group_feed_items where id = :id and group_id = :groupId for key share",
			new MapSqlParameterSource().addValue("id", feedId).addValue("groupId", groupId), Integer.class).isEmpty();
	}

	/** feedId → 리액션 상태. 리액션이 하나도 없는 소식은 맵에 없다. */
	public Map<String, ReactionState> reactionStates(Collection<String> feedIds, String userId) {
		Map<String, ReactionState> result = new HashMap<>();
		if (feedIds.isEmpty()) {
			return result;
		}
		// 개수와 mine에 같은 탈퇴 유예 제외 조건을 건다. 요청 도중 내 탈퇴가 커밋되면 한쪽만 빠져 CLAP=0인데 myReactions=[CLAP]이 될 수 있다(PR #91 2차 리뷰)
		jdbc.query("select r.feed_item_id, r.emoji, count(*) filter (where u.deleted_at is null) as c, "
				+ "coalesce(bool_or(r.user_id = :userId and u.deleted_at is null), false) as mine "
				+ "from group_feed_reactions r join users u on u.id = r.user_id "
				+ "where r.feed_item_id in (:ids) group by r.feed_item_id, r.emoji order by r.feed_item_id, r.emoji",
			new MapSqlParameterSource().addValue("ids", feedIds).addValue("userId", userId),
			rs -> {
				ReactionState state = result.computeIfAbsent(rs.getString("feed_item_id"),
					k -> new ReactionState(new HashMap<>(), new ArrayList<>()));
				state.counts().put(rs.getString("emoji"), rs.getInt("c"));
				if (rs.getBoolean("mine")) {
					state.mine().add(rs.getString("emoji"));
				}
			});
		return result;
	}

	/** 리액션 켜기. 이미 켜져 있으면 그대로(멱등). */
	public void addReaction(String feedId, String userId, GroupFeedReaction emoji) {
		jdbc.update("insert into group_feed_reactions (feed_item_id, user_id, emoji, created_at) "
				+ "values (:feedId, :userId, :emoji, now()) on conflict do nothing",
			new MapSqlParameterSource().addValue("feedId", feedId).addValue("userId", userId).addValue("emoji", emoji.name()));
	}

	/** 리액션 끄기. 없으면 그대로(멱등). */
	public void removeReaction(String feedId, String userId, GroupFeedReaction emoji) {
		jdbc.update("delete from group_feed_reactions where feed_item_id = :feedId and user_id = :userId and emoji = :emoji",
			new MapSqlParameterSource().addValue("feedId", feedId).addValue("userId", userId).addValue("emoji", emoji.name()));
	}

	/** before보다 오래된 소식을 지운다(리액션은 CASCADE). 지운 수. */
	public int deleteOlderThan(Instant before) {
		return jdbc.update("delete from group_feed_items where created_at < :before",
			new MapSqlParameterSource("before", Timestamp.from(before)));
	}
}
