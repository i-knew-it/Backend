package com.example.iknewit.group;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.group.dto.GroupCreateRequest;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 동시에 들어온 가입이 정원·참여 그룹 수 제한을 넘지 못하는지 본다. 두 요청이 각자 커밋해야 해서 테스트 트랜잭션 없이 돌리고
 * 만든 데이터는 직접 지운다. 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
class GroupConcurrencyTest {

	@Autowired
	GroupService groupService;
	@Autowired
	UserRepository userRepository;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	GroupOwnership groupOwnership;
	@Autowired
	TransactionTemplate transactionTemplate;

	private final List<String> userIds = new ArrayList<>();
	private final List<String> groupIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		for (String groupId : groupIds) {
			jdbcTemplate.update("delete from study_groups where id = ?", groupId);
		}
		for (String userId : userIds) {
			jdbcTemplate.update("delete from group_members where user_id = ?", userId);
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
	}

	private User saveUser() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("grpc-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("동시그룹")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		userIds.add(user.getId());
		return user;
	}

	private String createGroup(User owner, int maxMembers) {
		String groupId = groupService.create(owner.getId(),
			new GroupCreateRequest("동시 " + UUID.randomUUID().toString().substring(0, 6), null, "PUBLIC", maxMembers))
			.groupId();
		groupIds.add(groupId);
		return groupId;
	}

	// 두 작업을 동시에 출발시키고 각각의 결과(성공이면 null, 실패면 에러 코드)를 돌려준다
	private List<ErrorCode> runTogether(List<Callable<Object>> tasks) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<ErrorCode>> futures = new ArrayList<>();
			for (Callable<Object> task : tasks) {
				futures.add(pool.submit(() -> {
					start.await();
					try {
						task.call();
						return null;
					} catch (ApiException e) {
						return e.getErrorCode();
					}
				}));
			}
			start.countDown();
			List<ErrorCode> results = new ArrayList<>();
			for (Future<ErrorCode> future : futures) {
				results.add(future.get(20, TimeUnit.SECONDS));
			}
			return results;
		} finally {
			pool.shutdownNow();
		}
	}

	private int members(String groupId) {
		return jdbcTemplate.queryForObject("select count(*) from group_members where group_id = ?", Integer.class, groupId);
	}

	@Test
	void 한_자리_남은_그룹에_동시에_가입하면_한_명만_들어간다() throws Exception {
		User owner = saveUser();
		String groupId = createGroup(owner, 2);
		User first = saveUser();
		User second = saveUser();

		List<ErrorCode> results = runTogether(List.of(
			() -> groupService.joinPublic(first.getId(), groupId),
			() -> groupService.joinPublic(second.getId(), groupId)));

		assertThat(results).containsExactlyInAnyOrder(null, ErrorCode.GROUP_FULL);
		assertThat(members(groupId)).isEqualTo(2);
	}

	@Test
	void 참여_한도가_하나_남았을_때_두_그룹에_동시에_가입하면_하나만_된다() throws Exception {
		User joiner = saveUser();
		// 이미 4개 그룹에 참여한 상태
		for (int i = 0; i < 4; i++) {
			groupService.joinPublic(joiner.getId(), createGroup(saveUser(), 10));
		}
		String a = createGroup(saveUser(), 10);
		String b = createGroup(saveUser(), 10);

		List<ErrorCode> results = runTogether(List.of(
			() -> groupService.joinPublic(joiner.getId(), a),
			() -> groupService.joinPublic(joiner.getId(), b)));

		assertThat(results).containsExactlyInAnyOrder(null, ErrorCode.GROUP_JOIN_LIMIT_EXCEEDED);
		assertThat(jdbcTemplate.queryForObject("select count(*) from group_members where user_id = ?", Integer.class,
			joiner.getId())).isEqualTo(5);
	}

	private String role(String groupId, User user) {
		List<String> roles = jdbcTemplate.queryForList("select role from group_members where group_id = ? and user_id = ?",
			String.class, groupId, user.getId());
		return roles.isEmpty() ? null : roles.get(0);
	}

	/**
	 * 회원 탈퇴(AccountDeletionService.deleteAccount)와 같은 순서로 한 트랜잭션에서: 사용자 행 잠금 → deleted_at 기록 →
	 * (그 사이 다른 요청이 커밋됨) → 그룹 처리. between은 탈퇴가 아직 커밋되지 않은 상태에서 다른 스레드로 실행해 끝까지 기다린다.
	 */
	private void withdrawWhile(User user, Callable<Object> between) {
		transactionTemplate.executeWithoutResult(status -> {
			userRepository.findByIdForUpdate(user.getId()).orElseThrow();
			jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
			ExecutorService other = Executors.newSingleThreadExecutor();
			try {
				other.submit(between).get(20, TimeUnit.SECONDS);
			} catch (Exception e) {
				throw new IllegalStateException(e);
			} finally {
				other.shutdownNow();
			}
			groupOwnership.onAccountWithdrawn(user.getId());
		});
	}

	@Test
	void 탈퇴를_커밋하기_전에_방장이_나가며_나를_방장으로_올려도_탈퇴한_사용자가_방장으로_남지_않는다() throws Exception {
		User owner = saveUser();
		User leaving = saveUser();
		User active = saveUser();
		String groupId = createGroup(owner, 10);
		groupService.joinPublic(leaving.getId(), groupId);
		groupService.joinPublic(active.getId(), groupId);

		// leaving의 탈퇴가 커밋되기 전이라 방장의 나가기는 leaving을 활동 중으로 보고 방장으로 올린다(PR #89 리뷰의 경로)
		withdrawWhile(leaving, () -> {
			groupService.leave(owner.getId(), groupId);
			return null;
		});

		assertThat(role(groupId, leaving)).isEqualTo("MEMBER");
		assertThat(role(groupId, active)).isEqualTo("OWNER");
	}

	@Test
	void 탈퇴를_커밋하기_전에_방장을_넘겼으면_넘긴_지정을_다시_바꾸지_않는다() throws Exception {
		User owner = saveUser();
		User older = saveUser();
		User chosen = saveUser();
		String groupId = createGroup(owner, 10);
		groupService.joinPublic(older.getId(), groupId);
		groupService.joinPublic(chosen.getId(), groupId);

		withdrawWhile(owner, () -> groupService.changeOwner(owner.getId(), groupId,
			new com.example.iknewit.group.dto.GroupOwnerRequest(chosen.getId())));

		// 가장 오래된 멤버(older)가 아니라 직접 고른 chosen이 방장으로 남는다
		assertThat(role(groupId, chosen)).isEqualTo("OWNER");
		assertThat(role(groupId, older)).isEqualTo("MEMBER");
	}
}
