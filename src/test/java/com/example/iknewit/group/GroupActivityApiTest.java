package com.example.iknewit.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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

// 스터디 그룹 2단계: 출석판·그룹 스트릭·콕 찌르기. 테스트마다 롤백된다(콕 알림은 커밋 뒤에만 나가므로 여기서는 보내지 않는다)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GroupActivityApiTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	GroupActivityService activityService;

	// 서비스와 fixture가 같은 기준 시각을 쓴다: 오늘(한국 시간) 정오. 자정 전후에 실행해도 "오늘"이 어긋나지 않는다(PR #90 리뷰)
	private Instant now;
	private LocalDate today;

	@BeforeEach
	void fixClock() {
		today = LocalDate.now(GroupActivityService.GROUP_ZONE);
		now = today.atTime(12, 0).atZone(GroupActivityService.GROUP_ZONE).toInstant();
		activityService.useClock(Clock.fixed(now, ZoneOffset.UTC));
	}

	@AfterEach
	void restoreClock() {
		activityService.useClock(Clock.systemUTC());
	}

	private Timestamp daysAgo(int days) {
		return Timestamp.from(now.minus(Duration.ofDays(days)));
	}

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("grpa-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("출석")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	private ResultActions send(MockHttpServletRequestBuilder request, User user, String body) throws Exception {
		MockHttpServletRequestBuilder built = request.header(HttpHeaders.AUTHORIZATION,
			"Bearer " + jwtProvider.createAccessToken(user.getId()));
		if (body != null) {
			built = built.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mockMvc.perform(built);
	}

	private String create(User owner) throws Exception {
		String groupId = JsonPath.read(send(post("/groups"), owner, "{\"name\":\"출석 스터디\",\"visibility\":\"PUBLIC\"}")
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.groupId");
		joinedDaysAgo(groupId, owner, 30);
		return groupId;
	}

	// 가입 시각은 실제 시각으로 들어가므로 기준 시각 30일 전으로 옮겨 둔다(필요한 테스트는 joinedDaysAgo로 다시 바꾼다)
	private void join(User user, String groupId) throws Exception {
		send(post("/groups/" + groupId + "/join"), user, null).andExpect(status().isOk());
		joinedDaysAgo(groupId, user, 30);
	}

	// 그룹 활동은 한국 시간 날짜로 센다. 가입 시각을 기준 시각의 daysAgo일 전으로 옮긴다
	private void joinedDaysAgo(String groupId, User user, int daysAgo) {
		jdbcTemplate.update("update group_members set created_at = ? where group_id = ? and user_id = ?",
			daysAgo(daysAgo), groupId, user.getId());
	}

	// daysAgo일 전(한국 시간)에 제출한 답변. completed면 학습 완료
	private void answer(User user, int daysAgo, boolean completed) {
		String questionId = jdbcTemplate.queryForObject("select id from questions order by id limit 1", String.class);
		Timestamp at = daysAgo(daysAgo);
		jdbcTemplate.update("insert into answers (id, user_id, question_id, content, status, answered_date, created_at, "
				+ "updated_at) values (?, ?, ?, '테스트 답변입니다 열 글자 이상', cast(? as answer_status), ?, ?, ?)",
			UlidCreator.getMonotonicUlid().toString(), user.getId(), questionId, completed ? "COMPLETED" : "SUBMITTED",
			java.sql.Date.valueOf(today.minusDays(daysAgo)), at, at);
	}

	private ResultActions attendance(User user, String groupId) throws Exception {
		return send(get("/groups/" + groupId + "/attendance"), user, null);
	}

	private ResultActions poke(User user, String groupId, User target) throws Exception {
		return send(post("/groups/" + groupId + "/members/" + target.getId() + "/poke"), user, null);
	}

	// ---------- 출석판 ----------

	@Test
	void 출석판은_오늘_학습을_완료한_멤버와_그룹_스트릭_진행을_보여준다() throws Exception {
		User owner = saveUser();
		User done = saveUser();
		User notYet = saveUser();
		String groupId = create(owner);
		join(done, groupId);
		join(notYet, groupId);
		answer(done, 0, true);
		answer(owner, 0, false); // 제출만 하고 학습 완료 전

		attendance(owner, groupId).andExpect(status().isOk())
			.andExpect(jsonPath("$.today").value(today.toString()))
			.andExpect(jsonPath("$.members.length()").value(3))
			.andExpect(jsonPath("$.members[0].userId").value(owner.getId()))
			.andExpect(jsonPath("$.members[0].role").value("OWNER"))
			.andExpect(jsonPath("$.members[0].learnedToday").value(false))
			.andExpect(jsonPath("$.members[1].userId").value(done.getId()))
			.andExpect(jsonPath("$.members[1].learnedToday").value(true))
			.andExpect(jsonPath("$.members[2].learnedToday").value(false))
			.andExpect(jsonPath("$.members[2].pokedByMeToday").value(false))
			.andExpect(jsonPath("$.groupStreak.todayLearned").value(1))
			.andExpect(jsonPath("$.groupStreak.todayRequired").value(2))
			.andExpect(jsonPath("$.groupStreak.todayAchieved").value(false))
			.andExpect(jsonPath("$.groupStreak.current").value(0));
	}

	@Test
	void 그룹_스트릭은_절반_이상이_학습한_날의_연속이고_오늘을_채우면_오늘까지_센다() throws Exception {
		User a = saveUser();
		User b = saveUser();
		User c = saveUser();
		String groupId = create(a);
		join(b, groupId);
		join(c, groupId);
		for (User u : new User[] {a, b, c}) {
			joinedDaysAgo(groupId, u, 10);
		}
		// 3명 → 하루에 2명 이상. 1~3일 전은 2명, 4일 전은 1명(끊김), 5일 전은 2명
		for (int day = 1; day <= 3; day++) {
			answer(a, day, true);
			answer(b, day, true);
		}
		answer(a, 4, true);
		answer(a, 5, true);
		answer(c, 5, true);

		attendance(a, groupId).andExpect(jsonPath("$.groupStreak.current").value(3))
			.andExpect(jsonPath("$.groupStreak.todayAchieved").value(false));

		answer(b, 0, true);
		answer(c, 0, true);
		attendance(a, groupId).andExpect(jsonPath("$.groupStreak.current").value(4))
			.andExpect(jsonPath("$.groupStreak.todayLearned").value(2))
			.andExpect(jsonPath("$.groupStreak.todayAchieved").value(true));
	}

	@Test
	void 가입하기_전의_날은_그_멤버를_세지_않는다() throws Exception {
		User a = saveUser();
		User late = saveUser();
		String groupId = create(a);
		join(late, groupId);
		joinedDaysAgo(groupId, a, 10);
		joinedDaysAgo(groupId, late, 1);
		// 2일 전은 a 혼자 멤버였으므로 a만 학습해도 채움. 1일 전은 2명이라 1명이면 충분(절반 올림)
		answer(a, 2, true);
		answer(late, 1, true);

		attendance(a, groupId).andExpect(jsonPath("$.groupStreak.current").value(2));
	}

	@Test
	void 출석판은_멤버만_볼_수_있다() throws Exception {
		User owner = saveUser();
		String groupId = create(owner);
		attendance(saveUser(), groupId).andExpect(status().isForbidden());
		attendance(owner, "not-a-group").andExpect(status().isForbidden());
	}

	// ---------- 콕 찌르기 ----------

	@Test
	void 오늘_학습하지_않은_멤버를_찌르면_기록되고_같은_날_다시_찌를_수_없다() throws Exception {
		User owner = saveUser();
		User lazy = saveUser();
		String groupId = create(owner);
		join(lazy, groupId);

		poke(owner, groupId, lazy).andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForObject("select count(*) from group_pokes where user_id = ? and target_user_id = ? "
			+ "and poke_date = ?", Integer.class, owner.getId(), lazy.getId(),
			java.sql.Date.valueOf(today))).isEqualTo(1);
		attendance(owner, groupId).andExpect(jsonPath("$.members[1].pokedByMeToday").value(true));
		// 찔린 사람 화면에서는 내가 찌른 게 아니다
		attendance(lazy, groupId).andExpect(jsonPath("$.members[0].pokedByMeToday").value(false));

		poke(owner, groupId, lazy).andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ALREADY_POKED_TODAY"));
		// 다른 그룹에서도 같은 사람은 하루 한 번
		String other = create(owner);
		join(lazy, other);
		poke(owner, other, lazy).andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ALREADY_POKED_TODAY"));
		// 다른 사람은 따로 찌를 수 있다
		poke(lazy, groupId, owner).andExpect(status().isNoContent());
	}

	@Test
	void 찌른_그룹을_지워도_같은_날_같은_사람을_다시_찌를_수_없다() throws Exception {
		User owner = saveUser();
		User lazy = saveUser();
		String first = create(owner);
		String second = create(owner);
		join(lazy, first);
		join(lazy, second);

		poke(owner, first, lazy).andExpect(status().isNoContent());
		send(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/groups/" + first), owner, null)
			.andExpect(status().isNoContent());

		// 기록은 group_id만 비워진 채 남아 하루 한 번 제한이 유지된다(PR #90 리뷰)
		assertThat(jdbcTemplate.queryForObject("select count(*) from group_pokes where user_id = ? and group_id is null",
			Integer.class, owner.getId())).isEqualTo(1);
		poke(owner, second, lazy).andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ALREADY_POKED_TODAY"));
	}

	@Test
	void 오늘_이미_학습한_멤버는_찌를_수_없다() throws Exception {
		User owner = saveUser();
		User done = saveUser();
		String groupId = create(owner);
		join(done, groupId);
		answer(done, 0, true);

		poke(owner, groupId, done).andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("POKE_TARGET_ALREADY_LEARNED"));
	}

	@Test
	void 자기_자신이나_멤버가_아닌_사람은_찌를_수_없고_멤버가_아니면_찌를_수_없다() throws Exception {
		User owner = saveUser();
		User member = saveUser();
		User stranger = saveUser();
		String groupId = create(owner);
		join(member, groupId);

		poke(owner, groupId, owner).andExpect(status().isBadRequest());
		poke(owner, groupId, stranger).andExpect(status().isBadRequest());
		send(post("/groups/" + groupId + "/members/not-a-user/poke"), owner, null).andExpect(status().isBadRequest());
		poke(stranger, groupId, member).andExpect(status().isForbidden());

		// 탈퇴 유예 중인 멤버도 찌를 수 없다
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", member.getId());
		poke(owner, groupId, member).andExpect(status().isBadRequest());
		assertThat(jdbcTemplate.queryForObject("select count(*) from group_pokes where user_id = ?", Integer.class,
			owner.getId())).isZero();
	}
}
