package com.example.iknewit.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.user.AccountDeletionPolicy;
import com.example.iknewit.user.AccountPurgeService;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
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

// 스터디 그룹 기본 기능. 테스트마다 롤백된다
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GroupApiTest {

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;
	@Autowired
	GroupOwnership groupOwnership;
	@Autowired
	AccountPurgeService purgeService;
	@Autowired
	AccountDeletionPolicy deletionPolicy;

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("grp-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("그룹")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, User user) {
		return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtProvider.createAccessToken(user.getId()));
	}

	private ResultActions send(MockHttpServletRequestBuilder request, User user, String body) throws Exception {
		MockHttpServletRequestBuilder built = auth(request, user);
		if (body != null) {
			built = built.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mockMvc.perform(built);
	}

	private String create(User user, String name, String visibility) throws Exception {
		return create(user, "{\"name\":\"" + name + "\",\"visibility\":\"" + visibility + "\"}");
	}

	private String create(User user, String body) throws Exception {
		return read(send(post("/groups"), user, body).andExpect(status().isCreated()), "$.groupId");
	}

	private static String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

	private String inviteCode(String groupId) {
		return jdbcTemplate.queryForObject("select invite_code from study_groups where id = ?", String.class, groupId);
	}

	private String role(String groupId, User user) {
		List<String> roles = jdbcTemplate.queryForList("select role from group_members where group_id = ? and user_id = ?",
			String.class, groupId, user.getId());
		return roles.isEmpty() ? null : roles.get(0);
	}

	private int groups(String groupId) {
		return jdbcTemplate.queryForObject("select count(*) from study_groups where id = ?", Integer.class, groupId);
	}

	private void join(User user, String groupId) throws Exception {
		send(post("/groups/" + groupId + "/join"), user, null).andExpect(status().isOk());
	}

	// ---------- 만들기·조회 ----------

	@Test
	void 그룹을_만들면_방장이_되고_초대_코드와_멤버가_보인다() throws Exception {
		User owner = saveUser();
		ResultActions created = send(post("/groups"), owner,
			"{\"name\":\"  자바 스터디  \",\"description\":\"매일 한 문제\",\"visibility\":\"PRIVATE\",\"maxMembers\":10}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.name").value("자바 스터디"))
			.andExpect(jsonPath("$.visibility").value("PRIVATE"))
			.andExpect(jsonPath("$.maxMembers").value(10))
			.andExpect(jsonPath("$.memberCount").value(1))
			.andExpect(jsonPath("$.joined").value(true))
			.andExpect(jsonPath("$.myRole").value("OWNER"))
			.andExpect(jsonPath("$.rankingEnabled").value(true))
			.andExpect(jsonPath("$.members[0].userId").value(owner.getId()))
			.andExpect(jsonPath("$.members[0].role").value("OWNER"));
		assertThat(read(created, "$.inviteCode")).matches("[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{8}");

		send(get("/groups/me"), owner, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.groups.length()").value(1))
			.andExpect(jsonPath("$.groups[0].groupId").value(read(created, "$.groupId")))
			.andExpect(jsonPath("$.groups[0].role").value("OWNER"))
			.andExpect(jsonPath("$.groups[0].memberCount").value(1));
	}

	@Test
	void 정원을_생략하면_30명이고_잘못된_값은_400이다() throws Exception {
		User owner = saveUser();
		send(post("/groups"), owner, "{\"name\":\"기본 정원\",\"visibility\":\"PUBLIC\"}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.maxMembers").value(30));
		for (String body : new String[] {
			"{\"name\":\"가\",\"visibility\":\"PUBLIC\"}",
			"{\"name\":\"" + "가".repeat(31) + "\",\"visibility\":\"PUBLIC\"}",
			"{\"name\":\"좋은 이름\",\"visibility\":\"SECRET\"}",
			"{\"name\":\"좋은 이름\"}",
			"{\"name\":\"좋은 이름\",\"visibility\":\"PUBLIC\",\"maxMembers\":1}",
			"{\"name\":\"좋은 이름\",\"visibility\":\"PUBLIC\",\"maxMembers\":51}",
			"{\"name\":\"좋은 이름\",\"visibility\":\"PUBLIC\",\"description\":\"" + "가".repeat(201) + "\"}"}) {
			send(post("/groups"), owner, body).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		}
	}

	@Test
	void 만든_그룹은_3개_참여한_그룹은_5개까지다() throws Exception {
		User user = saveUser();
		for (int i = 0; i < 3; i++) {
			create(user, "내 그룹 " + i, "PRIVATE");
		}
		send(post("/groups"), user, "{\"name\":\"네 번째\",\"visibility\":\"PRIVATE\"}")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("GROUP_CREATE_LIMIT_EXCEEDED"));

		for (int i = 0; i < 2; i++) {
			join(user, create(saveUser(), "남의 그룹 " + i, "PUBLIC"));
		}
		String sixth = create(saveUser(), "여섯 번째", "PUBLIC");
		send(post("/groups/" + sixth + "/join"), user, null)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("GROUP_JOIN_LIMIT_EXCEEDED"));
	}

	@Test
	void 공개_그룹은_바로_참여하고_비공개_그룹은_id로_참여할_수_없다() throws Exception {
		User owner = saveUser();
		User other = saveUser();
		String open = create(owner, "공개 그룹", "PUBLIC");
		String closed = create(owner, "비공개 그룹", "PRIVATE");

		// 멤버가 아니면 공개 그룹은 요약만, 비공개 그룹은 403
		send(get("/groups/" + open), other, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.joined").value(false))
			.andExpect(jsonPath("$.members").doesNotExist())
			.andExpect(jsonPath("$.inviteCode").doesNotExist());
		send(get("/groups/" + closed), other, null).andExpect(status().isForbidden());
		send(post("/groups/" + closed + "/join"), other, null).andExpect(status().isForbidden());

		send(post("/groups/" + open + "/join"), other, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.joined").value(true))
			.andExpect(jsonPath("$.myRole").value("MEMBER"))
			.andExpect(jsonPath("$.memberCount").value(2));
		send(post("/groups/" + open + "/join"), other, null)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("ALREADY_GROUP_MEMBER"));
		// 없는 그룹·형식이 틀린 id도 같은 403
		send(get("/groups/01ARZ3NDEKTSV4RRFFQ69G5FAV"), other, null).andExpect(status().isForbidden());
		send(get("/groups/not-a-ulid"), other, null).andExpect(status().isForbidden());
	}

	@Test
	void 초대_코드로_참여하고_재발급하면_이전_코드는_쓸_수_없다() throws Exception {
		User owner = saveUser();
		User friend = saveUser();
		User late = saveUser();
		String groupId = create(owner, "코드 그룹", "PRIVATE");
		String code = inviteCode(groupId);

		// 대소문자·앞뒤 공백 무시
		send(post("/groups/join"), friend, "{\"inviteCode\":\"  " + code.toLowerCase() + " \"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.groupId").value(groupId))
			.andExpect(jsonPath("$.inviteCode").value(code));

		String renewed = read(send(post("/groups/" + groupId + "/invite-code"), owner, null)
			.andExpect(status().isOk()), "$.inviteCode");
		assertThat(renewed).isNotEqualTo(code);
		send(post("/groups/join"), late, "{\"inviteCode\":\"" + code + "\"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_INVITE_CODE"));
		for (String body : new String[] {"{}", "{\"inviteCode\":\"ABC\"}", "{\"inviteCode\":\"OOOOOOOO\"}"}) {
			send(post("/groups/join"), late, body).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INVITE_CODE"));
		}
		send(post("/groups/join"), late, "{\"inviteCode\":\"" + renewed + "\"}").andExpect(status().isOk());
		// 방장이 아니면 재발급 불가
		send(post("/groups/" + groupId + "/invite-code"), friend, null).andExpect(status().isForbidden());
	}

	@Test
	void 정원이_차면_409이다() throws Exception {
		User owner = saveUser();
		String groupId = create(owner, "{\"name\":\"둘만\",\"visibility\":\"PUBLIC\",\"maxMembers\":2}");
		join(saveUser(), groupId);
		send(post("/groups/" + groupId + "/join"), saveUser(), null)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("GROUP_FULL"));
	}

	@Test
	void 공개_그룹_목록은_최신순이고_이름으로_찾고_커서로_넘긴다() throws Exception {
		User owner = saveUser();
		User viewer = saveUser();
		String tag = "목록" + UUID.randomUUID().toString().substring(0, 6);
		String first = create(owner, tag + " 하나", "PUBLIC");
		String second = create(owner, tag + " 둘", "PUBLIC");
		create(owner, tag + " 비공개", "PRIVATE");
		String third = create(saveUser(), tag + " 셋", "PUBLIC");
		join(viewer, second);

		ResultActions page1 = send(get("/groups").param("query", tag).param("limit", "2"), viewer, null)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.items[0].groupId").value(third))
			.andExpect(jsonPath("$.items[1].groupId").value(second))
			.andExpect(jsonPath("$.items[1].joined").value(true))
			.andExpect(jsonPath("$.items[1].memberCount").value(2))
			.andExpect(jsonPath("$.nextCursor").value(second));
		send(get("/groups").param("query", tag).param("cursor", read(page1, "$.nextCursor")), viewer, null)
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].groupId").value(first))
			.andExpect(jsonPath("$.items[0].joined").value(false))
			.andExpect(jsonPath("$.nextCursor").doesNotExist());
		// LIKE 와일드카드는 글자 그대로 찾는다
		send(get("/groups").param("query", tag + "%"), viewer, null).andExpect(jsonPath("$.items.length()").value(0));

		for (String[] bad : new String[][] {{"limit", "0"}, {"limit", "51"}, {"cursor", "bad"}, {"query", "가".repeat(31)}}) {
			send(get("/groups").param(bad[0], bad[1]), viewer, null).andExpect(status().isBadRequest());
		}
	}

	// ---------- 나가기·강퇴·방장 ----------

	@Test
	void 멤버가_나가면_목록에서_빠지고_방장이_나가면_가장_먼저_들어온_멤버가_방장이_된다() throws Exception {
		User owner = saveUser();
		User early = saveUser();
		User later = saveUser();
		String groupId = create(owner, "나가기", "PUBLIC");
		join(early, groupId);
		join(later, groupId);

		send(delete("/groups/" + groupId + "/members/me"), later, null).andExpect(status().isNoContent());
		assertThat(role(groupId, later)).isNull();
		send(delete("/groups/" + groupId + "/members/me"), later, null).andExpect(status().isForbidden());

		send(delete("/groups/" + groupId + "/members/me"), owner, null).andExpect(status().isNoContent());
		assertThat(role(groupId, owner)).isNull();
		assertThat(role(groupId, early)).isEqualTo("OWNER");

		// 마지막 멤버(방장)가 나가면 그룹이 지워진다
		send(delete("/groups/" + groupId + "/members/me"), early, null).andExpect(status().isNoContent());
		assertThat(groups(groupId)).isZero();
	}

	@Test
	void 방장은_멤버를_내보내고_다른_멤버에게_방장을_넘긴다() throws Exception {
		User owner = saveUser();
		User member = saveUser();
		User troll = saveUser();
		User outsider = saveUser();
		String groupId = create(owner, "관리", "PUBLIC");
		join(member, groupId);
		join(troll, groupId);

		send(delete("/groups/" + groupId + "/members/" + troll.getId()), member, null).andExpect(status().isForbidden());
		send(delete("/groups/" + groupId + "/members/" + owner.getId()), owner, null).andExpect(status().isBadRequest());
		send(delete("/groups/" + groupId + "/members/" + outsider.getId()), owner, null).andExpect(status().isBadRequest());
		send(delete("/groups/" + groupId + "/members/" + troll.getId()), owner, null).andExpect(status().isNoContent());
		assertThat(role(groupId, troll)).isNull();

		send(patch("/groups/" + groupId + "/owner"), owner, "{\"userId\":\"" + outsider.getId() + "\"}")
			.andExpect(status().isBadRequest());
		send(patch("/groups/" + groupId + "/owner"), owner, "{\"userId\":\"" + member.getId() + "\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.myRole").value("MEMBER"))
			.andExpect(jsonPath("$.members[0].userId").value(member.getId()))
			.andExpect(jsonPath("$.members[0].role").value("OWNER"));
		assertThat(role(groupId, owner)).isEqualTo("MEMBER");
		// 이제 원래 방장은 방장 전용 작업을 할 수 없다
		send(post("/groups/" + groupId + "/invite-code"), owner, null).andExpect(status().isForbidden());
	}

	@Test
	void 방장은_그룹_정보를_바꾸고_정원은_지금_인원보다_작게_할_수_없다() throws Exception {
		User owner = saveUser();
		User member = saveUser();
		String groupId = create(owner,
			"{\"name\":\"수정 전\",\"description\":\"소개\",\"visibility\":\"PUBLIC\",\"maxMembers\":5}");
		join(member, groupId);
		join(saveUser(), groupId);

		send(patch("/groups/" + groupId), member, "{\"notice\":\"멤버는 못 바꿈\"}").andExpect(status().isForbidden());
		// 하나라도 틀리면 아무것도 바꾸지 않는다
		send(patch("/groups/" + groupId), owner, "{\"name\":\"바뀐 이름\",\"maxMembers\":2}")
			.andExpect(status().isBadRequest());
		send(get("/groups/" + groupId), owner, null).andExpect(jsonPath("$.name").value("수정 전"));

		send(patch("/groups/" + groupId), owner,
			"{\"name\":\"바뀐 이름\",\"description\":\"\",\"visibility\":\"PRIVATE\",\"maxMembers\":3,"
				+ "\"notice\":\" 이번 주 매일 하기 \",\"rankingEnabled\":false}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("바뀐 이름"))
			.andExpect(jsonPath("$.description").doesNotExist())
			.andExpect(jsonPath("$.visibility").value("PRIVATE"))
			.andExpect(jsonPath("$.maxMembers").value(3))
			.andExpect(jsonPath("$.notice").value("이번 주 매일 하기"))
			.andExpect(jsonPath("$.rankingEnabled").value(false));
		// 보내지 않은 항목은 그대로
		send(patch("/groups/" + groupId), owner, "{\"notice\":\"\"}")
			.andExpect(jsonPath("$.notice").doesNotExist())
			.andExpect(jsonPath("$.name").value("바뀐 이름"));
	}

	@Test
	void 방장이_그룹을_지우면_멤버도_함께_지워진다() throws Exception {
		User owner = saveUser();
		User member = saveUser();
		String groupId = create(owner, "삭제", "PUBLIC");
		join(member, groupId);

		send(delete("/groups/" + groupId), member, null).andExpect(status().isForbidden());
		send(delete("/groups/" + groupId), owner, null).andExpect(status().isNoContent());
		assertThat(groups(groupId)).isZero();
		assertThat(role(groupId, member)).isNull();
		send(get("/groups/" + groupId), member, null).andExpect(status().isForbidden());
		send(get("/groups/me"), member, null).andExpect(jsonPath("$.groups.length()").value(0));
	}

	// ---------- 회원 탈퇴·완전 삭제 ----------

	@Test
	void 탈퇴_유예_중인_멤버는_수와_목록에서_빠지고_방장이면_활동_중인_멤버에게_넘긴다() throws Exception {
		User owner = saveUser();
		User member = saveUser();
		String groupId = create(owner, "탈퇴", "PUBLIC");
		join(member, groupId);

		// 회원 탈퇴(AccountDeletionService.deleteAccount)와 같은 순서: deleted_at을 찍고 방장을 넘긴다
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", owner.getId());
		entityManager.clear();
		groupOwnership.onAccountWithdrawn(owner.getId());

		assertThat(role(groupId, member)).isEqualTo("OWNER");
		// 멤버 자격은 남는다(복구하면 일반 멤버로 돌아온다)
		assertThat(role(groupId, owner)).isEqualTo("MEMBER");
		send(get("/groups/" + groupId), member, null)
			.andExpect(jsonPath("$.memberCount").value(1))
			.andExpect(jsonPath("$.members.length()").value(1));
	}

	@Test
	void 완전_삭제하면_방장인_그룹은_남은_멤버에게_넘기고_혼자인_그룹은_지운다() throws Exception {
		User owner = saveUser();
		User member = saveUser();
		String shared = create(owner, "함께", "PUBLIC");
		String alone = create(owner, "혼자", "PRIVATE");
		join(member, shared);
		jdbcTemplate.update("update users set deleted_at = '2000-01-01T00:00:00Z' where id = ?", owner.getId());
		entityManager.clear();

		assertThat(purgeService.purge(owner.getId(), deletionPolicy.cutoff(Instant.now()))).isTrue();

		assertThat(role(shared, member)).isEqualTo("OWNER");
		assertThat(role(shared, owner)).isNull();
		assertThat(groups(alone)).isZero();
	}
}
