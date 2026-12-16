package com.example.iknewit.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.github.f4b6a3.ulid.UlidCreator;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// 스터디 그룹 4단계: 그룹 간 주간 순위. 테스트마다 롤백된다.
// 순위는 DB의 모든 그룹을 보므로 시작할 때 기존 그룹의 순위 참여를 끄고, 지난주 확정 결과·표식도 지운다
// (같은 트랜잭션이라 롤백된다). 순위 참여를 끈 기존 그룹도 확정 결과에는 RANKING_DISABLED로 저장되므로
// 확정 테스트는 저장한 전체 수가 아니라 이 테스트가 만든 그룹의 행만 확인한다(PR #92 리뷰)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GroupRankingApiTest {

	// 2026-12-16은 수요일: 이번 주는 12-14(월) ~ 12-20(일), 오늘까지 3일. 지난주는 12-07 ~ 12-13
	private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);
	private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);
	private static final LocalDate LAST_MONDAY = LocalDate.of(2026, 12, 7);

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	GroupRankingService rankingService;

	@BeforeEach
	void setUp() {
		Instant noon = TODAY.atTime(12, 0).atZone(GroupActivityService.GROUP_ZONE).toInstant();
		rankingService.useClock(Clock.fixed(noon, ZoneOffset.UTC));
		jdbcTemplate.update("update study_groups set ranking_enabled = false");
		jdbcTemplate.update("delete from group_weekly_rankings where week_start = ?", java.sql.Date.valueOf(LAST_MONDAY));
		jdbcTemplate.update("delete from group_weekly_ranking_runs where week_start = ?", java.sql.Date.valueOf(LAST_MONDAY));
	}

	private String storedStatus(String groupId) {
		return jdbcTemplate.queryForObject("select status from group_weekly_rankings where week_start = ? and group_id = ?",
			String.class, java.sql.Date.valueOf(LAST_MONDAY), groupId);
	}

	@AfterEach
	void restoreClock() {
		rankingService.useClock(Clock.systemUTC());
	}

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("grpr-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("순위")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	private ResultActions send(MockHttpServletRequestBuilder request, User user, String body) throws Exception {
		MockHttpServletRequestBuilder built = request.header(HttpHeaders.AUTHORIZATION,
			"Bearer " + jwtProvider.createAccessToken(user.getId()));
		if (body != null) {
			built = built.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mockMvc.perform(built);
	}

	// 멤버 n명(첫 번째가 방장)인 그룹. 모두 30일 전에 가입한 것으로 옮겨 둔다
	private Group group(String name, int members) throws Exception {
		List<User> users = new ArrayList<>();
		for (int i = 0; i < members; i++) {
			users.add(saveUser());
		}
		String groupId = JsonPath.read(send(post("/groups"), users.get(0),
				"{\"name\":\"" + name + "\",\"visibility\":\"PRIVATE\"}")
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.groupId");
		for (User user : users.subList(1, users.size())) {
			join(user, groupId);
		}
		for (User user : users) {
			joinedOn(groupId, user, TODAY.minusDays(30));
		}
		return new Group(groupId, users);
	}

	private record Group(String id, List<User> members) {
		User member(int i) {
			return members.get(i);
		}
	}

	private void join(User user, String groupId) {
		jdbcTemplate.update("insert into group_members (id, group_id, user_id, role, created_at) "
				+ "values (?, ?, ?, 'MEMBER', now())",
			UlidCreator.getMonotonicUlid().toString(), groupId, user.getId());
	}

	// 가입 시각을 그날(한국 시간) 09:00으로
	private void joinedOn(String groupId, User user, LocalDate date) {
		jdbcTemplate.update("update group_members set created_at = ? where group_id = ? and user_id = ?",
			at(date), groupId, user.getId());
	}

	private Timestamp at(LocalDate date) {
		return Timestamp.from(date.atTime(9, 0).atZone(GroupActivityService.GROUP_ZONE).toInstant());
	}

	// 그날(한국 시간) 제출한 답변. completed면 학습 완료
	private void answer(User user, LocalDate date, boolean completed) {
		String questionId = jdbcTemplate.queryForObject("select id from questions order by id limit 1", String.class);
		jdbcTemplate.update("insert into answers (id, user_id, question_id, content, status, answered_date, created_at, "
				+ "updated_at) values (?, ?, ?, '테스트 답변입니다 열 글자 이상', cast(? as answer_status), ?, ?, ?)",
			UlidCreator.getMonotonicUlid().toString(), user.getId(), questionId, completed ? "COMPLETED" : "SUBMITTED",
			java.sql.Date.valueOf(date), at(date), at(date));
	}

	private void learned(User user, LocalDate... dates) {
		for (LocalDate date : dates) {
			answer(user, date, true);
		}
	}

	private ResultActions rankings(User user, String week) throws Exception {
		return send(week == null ? get("/groups/rankings") : get("/groups/rankings").param("week", week), user, null);
	}

	// ---------- 이번 주 ----------

	@Test
	void 이번_주_참여율로_순위를_매기고_같으면_공동_순위다() throws Exception {
		LocalDate tue = MONDAY.plusDays(1);
		// A: 3명 × 3일 = 9칸 중 6칸 → 2/3
		Group a = group("순위 A", 3);
		learned(a.member(0), MONDAY, tue);
		learned(a.member(1), MONDAY, tue);
		learned(a.member(2), TODAY, tue);
		// B: 4명 × 3일 = 12칸 중 8칸 → 2/3 (A와 공동 1위, 학습한 칸이 많아 먼저)
		Group b = group("순위 B", 4);
		for (int i = 0; i < 4; i++) {
			learned(b.member(i), MONDAY, TODAY);
		}
		// C: 수요일에 들어온 멤버는 1칸만 센다 → 3 + 3 + 1 = 7칸 중 3칸 → 3위
		Group c = group("순위 C", 3);
		joinedOn(c.id(), c.member(2), TODAY);
		learned(c.member(0), MONDAY, tue);
		learned(c.member(2), TODAY);
		answer(c.member(2), MONDAY, true); // 가입 전 학습은 세지 않는다
		answer(c.member(1), TODAY, false); // 학습 완료 전은 세지 않는다
		answer(c.member(1), MONDAY.minusDays(1), true); // 지난주(일요일) 학습은 세지 않는다

		rankings(a.member(0), null).andExpect(status().isOk())
			.andExpect(jsonPath("$.week").value("CURRENT"))
			.andExpect(jsonPath("$.weekStart").value("2026-12-14"))
			.andExpect(jsonPath("$.weekEnd").value("2026-12-20"))
			.andExpect(jsonPath("$.asOf").value("2026-12-16"))
			.andExpect(jsonPath("$.finalized").value(false))
			.andExpect(jsonPath("$.items.length()").value(3))
			.andExpect(jsonPath("$.items[0].groupId").value(b.id()))
			.andExpect(jsonPath("$.items[0].rank").value(1))
			// 멤버가 아닌 비공개 그룹은 칸 수를 숨긴다
			.andExpect(jsonPath("$.items[0].learnedSlots").isEmpty())
			.andExpect(jsonPath("$.items[0].totalSlots").isEmpty())
			.andExpect(jsonPath("$.items[0].memberCount").value(4))
			.andExpect(jsonPath("$.items[0].participationRate").value(0.67))
			.andExpect(jsonPath("$.items[0].joined").value(false))
			.andExpect(jsonPath("$.items[1].groupId").value(a.id()))
			.andExpect(jsonPath("$.items[1].rank").value(1))
			.andExpect(jsonPath("$.items[1].joined").value(true))
			.andExpect(jsonPath("$.items[1].learnedSlots").value(6))
			.andExpect(jsonPath("$.items[1].totalSlots").value(9))
			.andExpect(jsonPath("$.items[1].visibility").value("PRIVATE"))
			.andExpect(jsonPath("$.items[1].name").value("순위 A"))
			.andExpect(jsonPath("$.items[2].groupId").value(c.id()))
			.andExpect(jsonPath("$.items[2].rank").value(3))
			.andExpect(jsonPath("$.items[2].participationRate").value(0.43))
			.andExpect(jsonPath("$.myGroups.length()").value(1))
			.andExpect(jsonPath("$.myGroups[0].groupId").value(a.id()))
			.andExpect(jsonPath("$.myGroups[0].status").value("RANKED"))
			.andExpect(jsonPath("$.myGroups[0].rank").value(1));

		// 공개 그룹이면 멤버가 아니어도 칸 수가 보인다
		jdbcTemplate.update("update study_groups set visibility = 'PUBLIC' where id = ?", c.id());
		rankings(a.member(0), null).andExpect(status().isOk())
			.andExpect(jsonPath("$.items[2].groupId").value(c.id()))
			.andExpect(jsonPath("$.items[2].learnedSlots").value(3))
			.andExpect(jsonPath("$.items[2].totalSlots").value(7));
	}

	@Test
	void 멤버_3명_미만이나_순위_참여를_끈_그룹은_빠지고_내_그룹에_이유를_보여준다() throws Exception {
		Group small = group("두 명 그룹", 2);
		learned(small.member(0), MONDAY);
		Group off = group("순위 끈 그룹", 3);
		send(patch("/groups/" + off.id()), off.member(0), "{\"rankingEnabled\":false}").andExpect(status().isOk());
		// 탈퇴 유예 중인 멤버는 세지 않아 3명 → 2명
		Group pending = group("유예 그룹", 3);
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", pending.member(2).getId());
		// 보는 사람(small의 방장)을 다른 두 그룹에도 넣는다. 내 그룹은 최근에 들어간 순
		User viewer = small.member(0);
		join(viewer, off.id());
		joinedOn(off.id(), viewer, TODAY.minusDays(20));
		join(viewer, pending.id());
		joinedOn(pending.id(), viewer, TODAY.minusDays(10));

		// 유예 그룹은 활동 중인 멤버 2명 + 보는 사람 = 3명이라 순위에 든다
		rankings(viewer, "current").andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].groupId").value(pending.id()))
			.andExpect(jsonPath("$.items[0].memberCount").value(3))
			.andExpect(jsonPath("$.myGroups.length()").value(3))
			.andExpect(jsonPath("$.myGroups[0].groupId").value(pending.id()))
			.andExpect(jsonPath("$.myGroups[0].status").value("RANKED"))
			.andExpect(jsonPath("$.myGroups[0].memberCount").value(3))
			.andExpect(jsonPath("$.myGroups[1].groupId").value(off.id()))
			.andExpect(jsonPath("$.myGroups[1].status").value("RANKING_DISABLED"))
			.andExpect(jsonPath("$.myGroups[1].rank").isEmpty())
			.andExpect(jsonPath("$.myGroups[1].memberCount").value(4))
			.andExpect(jsonPath("$.myGroups[2].groupId").value(small.id()))
			.andExpect(jsonPath("$.myGroups[2].status").value("NOT_ENOUGH_MEMBERS"))
			.andExpect(jsonPath("$.myGroups[2].learnedSlots").value(1))
			.andExpect(jsonPath("$.myGroups[2].totalSlots").value(6))
			.andExpect(jsonPath("$.myGroups[2].participationRate").value(0.17));

		// 보는 사람이 빠지면 유예 그룹도 2명이 되어 빠진다
		jdbcTemplate.update("delete from group_members where group_id = ? and user_id = ?", pending.id(), viewer.getId());
		rankings(off.member(0), null).andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(0));
	}

	@Test
	void week는_current나_last만_받는다() throws Exception {
		User user = saveUser();
		rankings(user, "LAST").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		rankings(user, "next").andExpect(status().isBadRequest());
	}

	// ---------- 지난주 ----------

	@Test
	void 지난주는_확정_전이면_계산해서_주고_확정하면_저장한_결과와_10위_안_소식을_남긴다() throws Exception {
		Group a = group("지난주 A", 3);
		Group b = group("지난주 B", 3);
		for (User user : a.members()) {
			learned(user, LAST_MONDAY, LAST_MONDAY.plusDays(6));
		}
		learned(b.member(0), LAST_MONDAY.plusDays(3));
		learned(a.member(0), MONDAY); // 이번 주 학습은 지난주에 세지 않는다

		rankings(a.member(0), "last").andExpect(status().isOk())
			.andExpect(jsonPath("$.week").value("LAST"))
			.andExpect(jsonPath("$.weekStart").value("2026-12-07"))
			.andExpect(jsonPath("$.asOf").value("2026-12-13"))
			.andExpect(jsonPath("$.finalized").value(false))
			.andExpect(jsonPath("$.items[0].groupId").value(a.id()))
			.andExpect(jsonPath("$.items[0].learnedSlots").value(6))
			.andExpect(jsonPath("$.items[0].totalSlots").value(21));

		assertThat(rankingService.finalizeLastWeek()).isPresent();
		assertThat(rankingService.finalizeLastWeek()).isEmpty(); // 이미 확정했으면 아무것도 하지 않는다
		assertThat(storedStatus(a.id())).isEqualTo("RANKED");
		assertThat(storedStatus(b.id())).isEqualTo("RANKED");

		// 확정 뒤 이번 주에 가입한 사람이 있어도 저장한 결과를 그대로 준다
		User late = saveUser();
		join(late, b.id());
		learned(b.member(1), LAST_MONDAY.plusDays(4)); // 확정 뒤 늦게 들어온 기록도 반영하지 않는다
		rankings(a.member(0), "last").andExpect(status().isOk())
			.andExpect(jsonPath("$.finalized").value(true))
			.andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.items[0].groupId").value(a.id()))
			.andExpect(jsonPath("$.items[0].rank").value(1))
			.andExpect(jsonPath("$.items[1].groupId").value(b.id()))
			.andExpect(jsonPath("$.items[1].rank").value(2))
			.andExpect(jsonPath("$.items[1].participationRate").value(0.05)) // 21칸 중 1칸
			.andExpect(jsonPath("$.items[1].memberCount").value(3));
		// 지난주 확정 뒤에 만든 그룹은 기록이 없다
		Group fresh = group("새 그룹", 3);
		rankings(fresh.member(0), "last").andExpect(status().isOk())
			.andExpect(jsonPath("$.myGroups[0].status").value("NO_RECORD"))
			.andExpect(jsonPath("$.myGroups[0].participationRate").isEmpty());

		// 피드: 10위 안이면 지난주 순위 소식이 그룹마다 하나(두 번 확정해도 하나)
		send(get("/groups/" + a.id() + "/feed"), a.member(1), null).andExpect(status().isOk())
			.andExpect(jsonPath("$.items[0].type").value("WEEKLY_RANK"))
			.andExpect(jsonPath("$.items[0].rank").value(1))
			.andExpect(jsonPath("$.items[0].actor").isEmpty());
		assertThat(jdbcTemplate.queryForObject("select count(*) from group_feed_items where type = 'WEEKLY_RANK' "
			+ "and group_id in (?, ?) and feed_date = ?", Integer.class, a.id(), b.id(),
			java.sql.Date.valueOf(MONDAY))).isEqualTo(2);
	}

	@Test
	void 그룹이_없던_주도_확정되고_확정한_주의_그룹이_모두_지워져도_확정_상태가_남는다() throws Exception {
		// 그룹이 하나도 없던 주: 결과 행은 없지만 확정은 된다
		LocalDate empty = LocalDate.of(2001, 1, 1);
		assertThat(rankingService.finalizeWeek(empty)).hasValue(0);
		assertThat(rankingService.finalizeWeek(empty)).isEmpty();

		// 지난주를 확정한 뒤 그 주의 그룹을 모두 지워도(결과 행은 CASCADE) 확정한 주로 남는다
		jdbcTemplate.update("delete from group_weekly_rankings where week_start = ?", java.sql.Date.valueOf(LAST_MONDAY));
		Group a = group("지울 그룹", 3);
		learned(a.member(0), LAST_MONDAY);
		assertThat(rankingService.finalizeLastWeek()).isPresent();
		jdbcTemplate.update("delete from group_weekly_rankings where week_start = ?", java.sql.Date.valueOf(LAST_MONDAY));
		jdbcTemplate.update("delete from study_groups where id = ?", a.id());
		assertThat(rankingService.finalizeLastWeek()).isEmpty();
		rankings(saveUser(), "last").andExpect(status().isOk())
			.andExpect(jsonPath("$.finalized").value(true))
			.andExpect(jsonPath("$.items.length()").value(0));
	}

	@Test
	void 순위_밖_그룹에는_소식을_남기지_않는다() throws Exception {
		List<Group> groups = new ArrayList<>();
		for (int i = 0; i < 11; i++) {
			Group g = group("열한 그룹 " + i, 3);
			// i가 클수록 참여율이 낮다: 0번은 3명 × 7일 학습, 10번은 아무도 안 함
			for (int d = 0; d < 10 - i && d < 7; d++) {
				learned(g.member(0), LAST_MONDAY.plusDays(d));
			}
			groups.add(g);
		}
		rankingService.finalizeWeek(LAST_MONDAY);
		Integer last = jdbcTemplate.queryForObject("select rank from group_weekly_rankings where week_start = ? "
			+ "and group_id = ?", Integer.class, java.sql.Date.valueOf(LAST_MONDAY), groups.get(10).id());
		assertThat(last).isEqualTo(11);
		assertThat(jdbcTemplate.queryForObject("select count(*) from group_feed_items where group_id = ? "
			+ "and type = 'WEEKLY_RANK'", Integer.class, groups.get(10).id())).isZero();
		assertThat(jdbcTemplate.queryForObject("select rank from group_feed_items where group_id = ? "
			+ "and type = 'WEEKLY_RANK'", Integer.class, groups.get(0).id())).isEqualTo(1);
	}
}
