package com.example.iknewit.group;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 출석판·그룹 스트릭·콕 찌르기에 쓰는 조회. 그룹 활동의 "하루"는 멤버 타임존과 상관없이 한국 시간 날짜다(2026-12-15 결정):
 * 학습을 완료한 답변의 제출 시각(answers.created_at)을 Asia/Seoul 날짜로 바꿔 센다. 자체 테이블 없이 answers를 읽는다.
 */
@Repository
public class GroupActivityQueryRepository {

	static final String GROUP_ZONE = "Asia/Seoul";

	private final NamedParameterJdbcTemplate jdbc;

	public GroupActivityQueryRepository(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** 사용자들이 from 이후(한국 시간 날짜, 포함) 학습을 완료한 날. 삭제된 답변은 빼고, 날짜마다 한 번만 담는다. */
	public Map<String, Set<LocalDate>> learnedDates(Collection<String> userIds, LocalDate from) {
		Map<String, Set<LocalDate>> result = new HashMap<>();
		if (userIds.isEmpty()) {
			return result;
		}
		MapSqlParameterSource params = new MapSqlParameterSource()
			.addValue("userIds", userIds)
			.addValue("from", Date.valueOf(from));
		jdbc.query("select distinct a.user_id, cast(a.created_at at time zone '" + GROUP_ZONE + "' as date) as d "
				+ "from answers a where a.user_id in (:userIds) and a.deleted_at is null and a.status = 'COMPLETED' "
				+ "and cast(a.created_at at time zone '" + GROUP_ZONE + "' as date) >= :from",
			params, rs -> {
				result.computeIfAbsent(rs.getString("user_id"), k -> new HashSet<>()).add(rs.getDate("d").toLocalDate());
			});
		return result;
	}

	/** 오늘(한국 시간) 학습을 완료했는지. */
	public boolean learnedOn(String userId, LocalDate date) {
		return learnedDates(List.of(userId), date).getOrDefault(userId, Set.of()).contains(date);
	}

	/** 이 사람이 date에 이미 찌른 대상들. */
	public Set<String> pokedTargets(String userId, LocalDate date) {
		return new HashSet<>(jdbc.queryForList(
			"select target_user_id from group_pokes where user_id = :userId and poke_date = :date",
			new MapSqlParameterSource().addValue("userId", userId).addValue("date", Date.valueOf(date)), String.class));
	}

	/**
	 * 찌르기를 기록한다. 같은 (찌른 사람, 대상, 날짜)가 이미 있으면 아무것도 하지 않고 false다(예외로 처리하면 PostgreSQL에서
	 * 트랜잭션이 중단되므로 ON CONFLICT DO NOTHING의 반환값으로 판단한다).
	 */
	public boolean insertPoke(String id, String groupId, String userId, String targetUserId, LocalDate date) {
		return jdbc.update("insert into group_pokes (id, group_id, user_id, target_user_id, poke_date, created_at) "
				+ "values (:id, :groupId, :userId, :targetUserId, :date, now()) "
				+ "on conflict on constraint uq_group_pokes_daily do nothing",
			new MapSqlParameterSource().addValue("id", id).addValue("groupId", groupId).addValue("userId", userId)
				.addValue("targetUserId", targetUserId).addValue("date", Date.valueOf(date))) == 1;
	}
}
