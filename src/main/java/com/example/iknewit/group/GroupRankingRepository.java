package com.example.iknewit.group;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 그룹 간 주간 순위 조회·저장. 참여율 집계는 자체 테이블 없이 group_members·users·answers를 읽고(이번 주, 확정 전의 지난주),
 * 확정한 지난주 결과만 group_weekly_rankings에 저장한다. 날짜는 그룹 활동과 같은 한국 시간이다.
 */
@Repository
public class GroupRankingRepository {

	private static final String ZONE = GroupActivityQueryRepository.GROUP_ZONE;

	/** 그룹 하나의 집계. memberCount는 기준일까지 가입한 활동 중인 멤버 수. */
	public record GroupScore(String groupId, String name, String visibility, boolean rankingEnabled, int memberCount,
		int learnedSlots, int totalSlots) {
	}

	/** 순위를 매긴(또는 저장된) 그룹 하나. rank는 status가 RANKED일 때만 값이 있다. */
	public record RankedGroup(String groupId, String name, String visibility, GroupRankingStatus status, Integer rank,
		int memberCount, int learnedSlots, int totalSlots) {
	}

	private final NamedParameterJdbcTemplate jdbc;

	public GroupRankingRepository(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * weekStart ~ asOf(포함)의 그룹별 참여 집계. 멤버마다 (가입한 날과 주 시작 중 늦은 날) ~ asOf의 날 수가 칸이고,
	 * 그 사이에 학습을 완료한(삭제 안 된) 답변의 제출일(한국 시간)이 학습한 칸이다. 탈퇴 유예 중인 멤버와 asOf 뒤에 들어온 멤버는 뺀다.
	 * 지금 멤버만 세므로 나간 멤버의 학습은 빠진다(그룹 스트릭과 같은 규칙). 멤버가 한 명도 없는 그룹은 결과에 없다.
	 */
	public List<GroupScore> scores(LocalDate weekStart, LocalDate asOf) {
		String joinedDate = "cast(gm.created_at at time zone '" + ZONE + "' as date)";
		String answeredDate = "cast(a.created_at at time zone '" + ZONE + "' as date)";
		String sql = "with m as ("
			+ "  select gm.group_id, gm.user_id, greatest(cast(:weekStart as date), " + joinedDate + ") as from_d"
			+ "  from group_members gm join users u on u.id = gm.user_id"
			+ "  where u.deleted_at is null and " + joinedDate + " <= cast(:asOf as date)"
			+ "), l as ("
			+ "  select m.group_id, m.user_id, count(distinct " + answeredDate + ") as n"
			+ "  from m join answers a on a.user_id = m.user_id and a.deleted_at is null and a.status = 'COMPLETED'"
			+ "   and " + answeredDate + " between m.from_d and cast(:asOf as date)"
			+ "  group by m.group_id, m.user_id"
			+ ") "
			+ "select g.id, g.name, g.visibility, g.ranking_enabled, count(*) as member_count,"
			+ " sum(cast(:asOf as date) - m.from_d + 1) as total_slots, coalesce(sum(l.n), 0) as learned_slots "
			+ "from m join study_groups g on g.id = m.group_id"
			+ " left join l on l.group_id = m.group_id and l.user_id = m.user_id "
			+ "group by g.id, g.name, g.visibility, g.ranking_enabled";
		return jdbc.query(sql,
			new MapSqlParameterSource().addValue("weekStart", Date.valueOf(weekStart)).addValue("asOf", Date.valueOf(asOf)),
			(rs, i) -> new GroupScore(rs.getString("id"), rs.getString("name"), rs.getString("visibility"),
				rs.getBoolean("ranking_enabled"), rs.getInt("member_count"), rs.getInt("learned_slots"),
				rs.getInt("total_slots")));
	}

	/**
	 * 그 주를 확정했는지. 결과 행이 아니라 주마다 하나인 확정 표식(group_weekly_ranking_runs, V24)으로 본다. 결과 행으로 보면
	 * 그룹이 없던 주는 확정해도 false이고, 확정 뒤 그 주의 그룹이 모두 지워지면 CASCADE로 다시 false가 된다(PR #92 리뷰).
	 */
	public boolean isFinalized(LocalDate weekStart) {
		return Boolean.TRUE.equals(jdbc.queryForObject(
			"select exists (select 1 from group_weekly_ranking_runs where week_start = :weekStart)",
			new MapSqlParameterSource("weekStart", Date.valueOf(weekStart)), Boolean.class));
	}

	/**
	 * 확정 표식을 먼저 넣어 그 주의 확정을 선점한다. 이미 있으면 false(이미 확정했거나, 다른 실행이 확정 중이면 그 커밋을
	 * 기다린 뒤 false). 결과·피드와 같은 트랜잭션이라 확정이 실패하면 표식도 롤백된다.
	 */
	public boolean claimRun(LocalDate weekStart) {
		return jdbc.update("insert into group_weekly_ranking_runs (week_start, group_count, finalized_at) "
				+ "values (:weekStart, 0, now()) on conflict (week_start) do nothing",
			new MapSqlParameterSource("weekStart", Date.valueOf(weekStart))) == 1;
	}

	/**
	 * 모든 그룹 행을 id 순으로 잠근다(FOR SHARE). 확정이 끝날 때까지 그룹 수정(순위 참여 끄기 등)·삭제가 기다리고, 먼저 진행 중이던
	 * 변경은 그 커밋을 기다린다. 다른 그룹 작업과 같은 id 순서라 교착이 없다.
	 */
	public void lockAllGroups() {
		jdbc.query("select id from study_groups order by id for share", rs -> {
		});
	}

	/** 확정한 주에 저장한 그룹 수를 남긴다. */
	public void completeRun(LocalDate weekStart, int groupCount) {
		jdbc.update("update group_weekly_ranking_runs set group_count = :groupCount where week_start = :weekStart",
			new MapSqlParameterSource("weekStart", Date.valueOf(weekStart)).addValue("groupCount", groupCount));
	}

	/** 확정 결과 한 줄을 저장한다. 이미 있으면 아무것도 하지 않고 false(두 번 확정해도 소식이 겹치지 않게). */
	public boolean insert(LocalDate weekStart, RankedGroup group) {
		return jdbc.update("insert into group_weekly_rankings (week_start, group_id, status, rank, member_count, "
				+ "learned_slots, total_slots, created_at) values (:weekStart, :groupId, :status, :rank, :memberCount, "
				+ ":learnedSlots, :totalSlots, now()) on conflict (week_start, group_id) do nothing",
			new MapSqlParameterSource().addValue("weekStart", Date.valueOf(weekStart))
				.addValue("groupId", group.groupId()).addValue("status", group.status().name())
				.addValue("rank", group.rank()).addValue("memberCount", group.memberCount())
				.addValue("learnedSlots", group.learnedSlots()).addValue("totalSlots", group.totalSlots())) == 1;
	}

	/** 그 주의 확정 결과. 이름·공개 여부는 지금 그룹의 값이고, 그사이 지워진 그룹은 CASCADE로 없다. */
	public List<RankedGroup> findWeek(LocalDate weekStart) {
		return jdbc.query("select r.group_id, g.name, g.visibility, r.status, r.rank, r.member_count, r.learned_slots, "
				+ "r.total_slots from group_weekly_rankings r join study_groups g on g.id = r.group_id "
				+ "where r.week_start = :weekStart",
			new MapSqlParameterSource("weekStart", Date.valueOf(weekStart)),
			(rs, i) -> new RankedGroup(rs.getString("group_id"), rs.getString("name"), rs.getString("visibility"),
				GroupRankingStatus.valueOf(rs.getString("status")), (Integer) rs.getObject("rank"),
				rs.getInt("member_count"), rs.getInt("learned_slots"), rs.getInt("total_slots")));
	}
}
