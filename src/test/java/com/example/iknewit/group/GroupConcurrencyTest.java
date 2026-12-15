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
}
