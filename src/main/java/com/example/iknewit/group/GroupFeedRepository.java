package com.example.iknewit.group;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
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

	/** 피드 한 줄. userId·nickname·profileImageKey는 그룹 스트릭 소식이면 null이다. */
	public record FeedRow(String id, String type, String userId, String nickname, String profileImageKey,
		String conceptTag, Integer streak, Instant createdAt) {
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
			"select f.id, f.type, f.user_id, u.nickname, u.profile_image_key, f.concept_tag, f.streak, f.created_at "
				+ "from group_feed_items f left join users u on u.id = f.user_id "
				+ "where f.group_id = :groupId and (f.user_id is null or u.deleted_at is null) ");
		if (afterId != null) {
			sql.append("and f.id < :afterId ");
			params.addValue("afterId", afterId);
		}
		sql.append("order by f.id desc limit :limit");
		return jdbc.query(sql.toString(), params, (rs, i) -> new FeedRow(rs.getString("id"), rs.getString("type"),
			rs.getString("user_id"), rs.getString("nickname"), rs.getString("profile_image_key"),
			rs.getString("concept_tag"), (Integer) rs.getObject("streak"),
			rs.getTimestamp("created_at").toInstant()));
	}

	/** 이 그룹의 소식인지(리액션 대상 확인). */
	public boolean existsInGroup(String feedId, String groupId) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"select exists (select 1 from group_feed_items where id = :id and group_id = :groupId)",
			new MapSqlParameterSource().addValue("id", feedId).addValue("groupId", groupId), Boolean.class));
	}

	/** 소식별 리액션 수: feedId → (emoji → 수). 탈퇴 유예 중인 사용자의 리액션은 세지 않는다. */
	public Map<String, Map<String, Integer>> countReactions(Collection<String> feedIds) {
		Map<String, Map<String, Integer>> result = new HashMap<>();
		if (feedIds.isEmpty()) {
			return result;
		}
		jdbc.query("select r.feed_item_id, r.emoji, count(*) as c from group_feed_reactions r join users u on u.id = r.user_id "
				+ "where r.feed_item_id in (:ids) and u.deleted_at is null group by r.feed_item_id, r.emoji",
			new MapSqlParameterSource("ids", feedIds),
			rs -> {
				result.computeIfAbsent(rs.getString("feed_item_id"), k -> new HashMap<>())
					.put(rs.getString("emoji"), rs.getInt("c"));
			});
		return result;
	}

	/** 내가 누른 리액션: feedId → emoji 목록. */
	public Map<String, List<String>> myReactions(Collection<String> feedIds, String userId) {
		Map<String, List<String>> result = new HashMap<>();
		if (feedIds.isEmpty()) {
			return result;
		}
		jdbc.query("select feed_item_id, emoji from group_feed_reactions where feed_item_id in (:ids) and user_id = :userId "
				+ "order by emoji", new MapSqlParameterSource().addValue("ids", feedIds).addValue("userId", userId),
			rs -> {
				result.computeIfAbsent(rs.getString("feed_item_id"), k -> new java.util.ArrayList<>())
					.add(rs.getString("emoji"));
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
