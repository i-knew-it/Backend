package com.example.iknewit.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

// 스터디 그룹 3단계: 활동 피드·응원 리액션. 학습 완료는 실제 API(POST /answers/:id/complete)로 일으킨다. 테스트마다 롤백된다
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GroupFeedApiTest {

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
	@Autowired
	GroupFeedCleanupScheduler cleanupScheduler;

	// 그룹 활동의 기준 시각: 오늘(한국 시간) 정오. 서비스와 fixture가 같은 값을 쓴다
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

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("grpf-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("피드")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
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
		String groupId = JsonPath.read(send(post("/groups"), owner, "{\"name\":\"피드 스터디\",\"visibility\":\"PUBLIC\"}")
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.groupId");
		joinedDaysAgo(groupId, owner);
		return groupId;
	}

	private void join(User user, String groupId) throws Exception {
		send(post("/groups/" + groupId + "/join"), user, null).andExpect(status().isOk());
		joinedDaysAgo(groupId, user);
	}

	private void joinedDaysAgo(String groupId, User user) {
		jdbcTemplate.update("update group_members set created_at = ? where group_id = ? and user_id = ?",
			Timestamp.from(now.minus(Duration.ofDays(30))), groupId, user.getId());
	}

	private String questionId() {
		return jdbcTemplate.queryForObject("select id from questions order by id limit 1", String.class);
	}

	private String conceptTag(String questionId) {
		return jdbcTemplate.queryForObject("select concept_tag from questions where id = ?", String.class, questionId);
	}

	// daysAgo일 전(한국 시간)에 제출하고 AI 피드백까지 받은 답변. completed면 이미 학습 완료
	private String answer(User user, int daysAgo, boolean completed) {
		String id = UlidCreator.getMonotonicUlid().toString();
		Timestamp at = Timestamp.from(now.minus(Duration.ofDays(daysAgo)));
		jdbcTemplate.update("insert into answers (id, user_id, question_id, content, status, feedback_status, answered_date, "
				+ "created_at, updated_at) values (?, ?, ?, '테스트 답변입니다 열 글자 이상', cast(? as answer_status), "
				+ "cast('COMPLETED' as feedback_status), ?, ?, ?)",
			id, user.getId(), questionId(), completed ? "COMPLETED" : "SUBMITTED",
			java.sql.Date.valueOf(today.minusDays(daysAgo)), at, at);
		return id;
	}

	private void complete(User user, String answerId) throws Exception {
		send(post("/answers/" + answerId + "/complete"), user, null).andExpect(status().isOk());
	}

	private ResultActions feed(User user, String groupId) throws Exception {
		return send(get("/groups/" + groupId + "/feed"), user, null);
	}

	private int feedCount(String groupId, String type) {
		return jdbcTemplate.queryForObject("select count(*) from group_feed_items where group_id = ? and type = ?",
			Integer.class, groupId, type);
	}

	// ---------- 소식 쌓기 ----------

	@Test
	void 학습을_완료하면_내가_속한_그룹마다_분야와_함께_소식이_쌓인다() throws Exception {
		User me = saveUser();
		String first = create(me);
		String second = create(saveUser());
		join(me, second);

		complete(me, answer(me, 0, false));

		String tag = conceptTag(questionId());
		for (String groupId : List.of(first, second)) {
			feed(me, groupId).andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].type").value("LEARNED"))
				.andExpect(jsonPath("$.items[0].actor.userId").value(me.getId()))
				.andExpect(jsonPath("$.items[0].conceptTag").value(tag))
				.andExpect(jsonPath("$.items[0].streak").doesNotExist())
				.andExpect(jsonPath("$.items[0].reactions.CLAP").value(0))
				.andExpect(jsonPath("$.items[0].myReactions.length()").value(0));
		}
	}

	@Test
	void 그룹이_없으면_아무것도_쌓이지_않고_이미_완료한_답변은_다시_쌓이지_않는다() throws Exception {
		User loner = saveUser();
		complete(loner, answer(loner, 0, false));
		assertThat(jdbcTemplate.queryForObject("select count(*) from group_feed_items where user_id = ?", Integer.class,
			loner.getId())).isZero();

		User me = saveUser();
		String groupId = create(me);
		String answerId = answer(me, 0, false);
		complete(me, answerId);
		complete(me, answerId); // 멱등: 두 번째는 처리하지 않는다
		assertThat(feedCount(groupId, "LEARNED")).isEqualTo(1);
	}

	@Test
	void 개인_스트릭이_3일이_되면_달성_소식이_쌓인다() throws Exception {
		User me = saveUser();
		String groupId = create(me);
		jdbcTemplate.update("insert into user_streaks (id, user_id, current_streak, longest_streak, last_learned_date, "
				+ "created_at, updated_at) values (?, ?, 2, 2, ?, now(), now())",
			UlidCreator.getMonotonicUlid().toString(), me.getId(), java.sql.Date.valueOf(today.minusDays(1)));

		complete(me, answer(me, 0, false));

		feed(me, groupId).andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.items[0].type").value("STREAK_MILESTONE"))
			.andExpect(jsonPath("$.items[0].streak").value(3))
			.andExpect(jsonPath("$.items[1].type").value("LEARNED"));
	}

	@Test
	void 그룹_스트릭이_3일이_되면_그날_한_번만_달성_소식이_쌓인다() throws Exception {
		User a = saveUser();
		User b = saveUser();
		String groupId = create(a);
		join(b, groupId);
		// 2명 → 하루 1명 이상. 1·2일 전에 a가 학습했으므로 오늘 누군가 학습하면 3일
		answer(a, 1, true);
		answer(a, 2, true);

		complete(b, answer(b, 0, false));
		complete(a, answer(a, 0, false)); // 같은 날 두 번째 완료: 그룹 스트릭 소식은 그대로 하나

		assertThat(feedCount(groupId, "GROUP_STREAK_MILESTONE")).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("select streak from group_feed_items where group_id = ? and type = ?",
			Integer.class, groupId, "GROUP_STREAK_MILESTONE")).isEqualTo(3);
		feed(a, groupId).andExpect(jsonPath("$.items[?(@.type == 'GROUP_STREAK_MILESTONE')].actor").value(
			org.hamcrest.Matchers.contains(org.hamcrest.Matchers.nullValue())));
	}

	// ---------- 조회 ----------

	@Test
	void 피드는_멤버만_볼_수_있고_최신순_커서로_넘긴다() throws Exception {
		User me = saveUser();
		String groupId = create(me);
		for (int i = 0; i < 3; i++) {
			jdbcTemplate.update("insert into group_feed_items (id, group_id, user_id, type, concept_tag, feed_date) "
					+ "values (?, ?, ?, 'LEARNED', 'DB', ?)", UlidCreator.getMonotonicUlid().toString(), groupId, me.getId(),
				java.sql.Date.valueOf(today));
		}

		String body = feed(me, groupId).andReturn().getResponse().getContentAsString();
		send(get("/groups/" + groupId + "/feed?limit=2"), me, null)
			.andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.items[0].feedId").value((String) JsonPath.read(body, "$.items[0].feedId")))
			.andExpect(jsonPath("$.nextCursor").value((String) JsonPath.read(body, "$.items[1].feedId")));
		send(get("/groups/" + groupId + "/feed?limit=2&cursor=" + JsonPath.read(body, "$.items[1].feedId")), me, null)
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.nextCursor").doesNotExist());

		feed(saveUser(), groupId).andExpect(status().isForbidden());
		send(get("/groups/" + groupId + "/feed?limit=0"), me, null).andExpect(status().isBadRequest());
		send(get("/groups/" + groupId + "/feed?cursor=bad"), me, null).andExpect(status().isBadRequest());

		// 탈퇴 유예 중인 사용자의 소식은 보이지 않는다
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", me.getId());
		User other = saveUser();
		join(other, groupId);
		feed(other, groupId).andExpect(jsonPath("$.items.length()").value(0));
	}

	// ---------- 리액션 ----------

	@Test
	void 리액션은_종류마다_켜고_끄고_여러_번_눌러도_한_번이다() throws Exception {
		User me = saveUser();
		User friend = saveUser();
		String groupId = create(me);
		join(friend, groupId);
		complete(me, answer(me, 0, false));
		String feedId = JsonPath.read(feed(me, groupId).andReturn().getResponse().getContentAsString(), "$.items[0].feedId");
		String path = "/groups/" + groupId + "/feed/" + feedId + "/reactions/";

		send(put(path + "CLAP"), friend, null).andExpect(status().isOk())
			.andExpect(jsonPath("$.reactions.CLAP").value(1))
			.andExpect(jsonPath("$.myReactions[0]").value("CLAP"));
		send(put(path + "CLAP"), friend, null).andExpect(jsonPath("$.reactions.CLAP").value(1));
		send(put(path + "FIRE"), friend, null).andExpect(jsonPath("$.myReactions.length()").value(2));
		send(put(path + "CLAP"), me, null).andExpect(jsonPath("$.reactions.CLAP").value(2))
			.andExpect(jsonPath("$.myReactions.length()").value(1));

		feed(friend, groupId).andExpect(jsonPath("$.items[0].reactions.CLAP").value(2))
			.andExpect(jsonPath("$.items[0].reactions.FIRE").value(1))
			.andExpect(jsonPath("$.items[0].reactions.MUSCLE").value(0))
			.andExpect(jsonPath("$.items[0].myReactions.length()").value(2));

		send(delete(path + "CLAP"), friend, null).andExpect(jsonPath("$.reactions.CLAP").value(1))
			.andExpect(jsonPath("$.myReactions[0]").value("FIRE"));
		send(delete(path + "CLAP"), friend, null).andExpect(status().isOk());

		send(put(path + "HEART"), friend, null).andExpect(status().isBadRequest());
		send(put(path + "CLAP"), saveUser(), null).andExpect(status().isForbidden());
		// 다른 그룹 경로로 이 소식에 누를 수 없다
		String other = create(friend);
		send(put("/groups/" + other + "/feed/" + feedId + "/reactions/CLAP"), friend, null)
			.andExpect(status().isForbidden());
	}

	// ---------- 보관 ----------

	@Test
	void 삼십일_지난_소식은_리액션과_함께_지워진다() throws Exception {
		User me = saveUser();
		String groupId = create(me);
		String old = UlidCreator.getMonotonicUlid().toString();
		String recent = UlidCreator.getMonotonicUlid().toString();
		jdbcTemplate.update("insert into group_feed_items (id, group_id, user_id, type, feed_date, created_at) "
			+ "values (?, ?, ?, 'LEARNED', ?, ?)", old, groupId, me.getId(), java.sql.Date.valueOf(today.minusDays(31)),
			Timestamp.from(now.minus(Duration.ofDays(31))));
		jdbcTemplate.update("insert into group_feed_items (id, group_id, user_id, type, feed_date, created_at) "
			+ "values (?, ?, ?, 'LEARNED', ?, ?)", recent, groupId, me.getId(), java.sql.Date.valueOf(today.minusDays(29)),
			Timestamp.from(now.minus(Duration.ofDays(29))));
		jdbcTemplate.update("insert into group_feed_reactions (feed_item_id, user_id, emoji) values (?, ?, 'CLAP')", old,
			me.getId());

		cleanupScheduler.run(now);

		assertThat(jdbcTemplate.queryForList("select id from group_feed_items where group_id = ?", String.class, groupId))
			.containsExactly(recent);
		assertThat(jdbcTemplate.queryForObject("select count(*) from group_feed_reactions where feed_item_id = ?",
			Integer.class, old)).isZero();
	}
}
