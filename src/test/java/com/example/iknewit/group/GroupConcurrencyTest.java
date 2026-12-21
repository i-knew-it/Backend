package com.example.iknewit.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

import org.mockito.Mockito;
import org.mockito.stubbing.Answer;

import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.group.dto.GroupCreateRequest;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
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
	GroupRankingService rankingService;
	@Autowired
	TransactionTemplate transactionTemplate;
	// 탈퇴 처리가 그룹 행을 잠그기 직전에 멈추게 하려고 감싼다(그 밖의 호출은 실제 메서드 그대로)
	@MockitoSpyBean
	StudyGroupRepository groupRepository;

	/** 이 스레드가 그룹 행을 처음 잠그려 할 때 reached를 알리고 proceed까지 기다린다. */
	private record PauseBeforeLock(Thread thread, CountDownLatch reached, CountDownLatch proceed) {
	}

	private volatile PauseBeforeLock pause;

	@BeforeEach
	void pauseHook() {
		// 저장소는 JDK 프록시라 callRealMethod를 쓸 수 없다. 스파이의 기본 동작(실제 빈에 위임)을 그대로 부른다
		Answer<?> real = Mockito.mockingDetails(groupRepository).getMockCreationSettings().getDefaultAnswer();
		doAnswer(invocation -> {
			PauseBeforeLock p = pause;
			if (p != null && Thread.currentThread() == p.thread() && p.reached().getCount() > 0) {
				p.reached().countDown();
				if (!p.proceed().await(20, TimeUnit.SECONDS)) {
					throw new IllegalStateException("끼어들 요청이 끝나지 않음");
				}
			}
			return real.answer(invocation);
		}).when(groupRepository).findByIdForUpdate(anyString());
	}

	// 순위 확정은 DB의 모든 그룹을 저장하므로 아주 옛날 주(월요일)를 쓴다. 이 테스트가 가입일을 옮긴 그룹만 집계에 들어간다
	private static final LocalDate OLD_WEEK = LocalDate.of(2001, 1, 1);

	private final List<String> userIds = new ArrayList<>();
	private final List<String> groupIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		jdbcTemplate.update("delete from group_weekly_rankings where week_start = ?", Date.valueOf(OLD_WEEK));
		jdbcTemplate.update("delete from group_weekly_ranking_runs where week_start = ?", Date.valueOf(OLD_WEEK));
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
	 * 그룹 처리. 탈퇴는 다른 스레드에서 돌리고, 그룹 처리가 내 그룹 목록을 읽은 뒤 <b>그룹 행을 잠그기 직전</b>에 멈춘다.
	 * 그 사이 between(다른 요청)을 이 스레드에서 실행해 커밋시킨 뒤 탈퇴를 이어 간다(PR #89 2차 리뷰가 짚은 끼어들기 순서).
	 * 잠금 전에 방장 여부를 골라 두는 구현이면 between의 변경을 놓친다.
	 */
	private void withdrawInterleaved(User user, Callable<Object> between) throws Exception {
		CountDownLatch reached = new CountDownLatch(1);
		CountDownLatch proceed = new CountDownLatch(1);
		ExecutorService withdrawal = Executors.newSingleThreadExecutor();
		try {
			Future<?> done = withdrawal.submit(() -> {
				pause = new PauseBeforeLock(Thread.currentThread(), reached, proceed);
				transactionTemplate.executeWithoutResult(status -> {
					userRepository.findByIdForUpdate(user.getId()).orElseThrow();
					jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
					groupOwnership.onAccountWithdrawn(user.getId());
				});
			});
			assertThat(reached.await(20, TimeUnit.SECONDS)).as("탈퇴가 그룹 잠금 직전에 도착").isTrue();
			between.call();
			proceed.countDown();
			done.get(20, TimeUnit.SECONDS);
		} finally {
			proceed.countDown();
			pause = null;
			withdrawal.shutdownNow();
		}
	}

	/**
	 * 회원 탈퇴와 같은 순서로 그룹 처리까지 마친 뒤 <b>커밋하기 직전</b>에 other(다른 요청)를 다른 스레드에서 출발시키고,
	 * other가 끝나거나 2초가 지나면 탈퇴를 커밋한다. 탈퇴 처리가 그룹 행을 잠갔다면 other는 그 잠금에 막혀 탈퇴가 커밋된 뒤에
	 * 실행되고(탈퇴한 사용자가 보임), 잠그지 않았다면 other가 먼저 커밋된다(목록을 읽은 뒤 다른 요청이 커밋되는 경우).
	 */
	private void withdrawThenRaceBeforeCommit(User user, Callable<Object> other) throws Exception {
		ExecutorService pool = Executors.newSingleThreadExecutor();
		try {
			Future<Object> racing = transactionTemplate.execute(status -> {
				userRepository.findByIdForUpdate(user.getId()).orElseThrow();
				jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
				groupOwnership.onAccountWithdrawn(user.getId());
				Future<Object> f = pool.submit(other);
				try {
					f.get(2, TimeUnit.SECONDS);
				} catch (java.util.concurrent.TimeoutException blockedByLock) {
					// 그룹 잠금에 막힘: 커밋하면 풀린다
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
				return f;
			});
			racing.get(20, TimeUnit.SECONDS);
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	void 탈퇴를_커밋하기_전에_방장이_나가며_나를_방장으로_올려도_탈퇴한_사용자가_방장으로_남지_않는다() throws Exception {
		User owner = saveUser();
		User leaving = saveUser();
		User active = saveUser();
		String groupId = createGroup(owner, 10);
		groupService.joinPublic(leaving.getId(), groupId);
		groupService.joinPublic(active.getId(), groupId);

		// leaving은 방장이 아니지만, 탈퇴 처리는 leaving이 속한 그룹을 모두 잠가야 한다. 잠그지 않으면(잠그기 전에 방장 여부로
		// 거르면) 탈퇴가 커밋되기 전에 방장의 나가기가 먼저 커밋되고, 그때 leaving은 활동 중으로 보이며 가장 먼저 가입했으므로
		// 방장이 된다 → 탈퇴한 사용자가 방장으로 남는다(PR #89 리뷰의 경로). 잠갔다면 나가기는 탈퇴 커밋 뒤에 active를 고른다
		withdrawThenRaceBeforeCommit(leaving, () -> {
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

		withdrawInterleaved(owner, () -> groupService.changeOwner(owner.getId(), groupId,
			new com.example.iknewit.group.dto.GroupOwnerRequest(chosen.getId())));

		// 탈퇴 처리가 목록을 읽을 때 owner는 OWNER였지만 잠그기 전에 chosen에게 넘겼다.
		// 가장 오래된 멤버(older)가 아니라 직접 고른 chosen이 방장으로 남는다
		assertThat(role(groupId, chosen)).isEqualTo("OWNER");
		assertThat(role(groupId, older)).isEqualTo("MEMBER");
	}

	// 멤버 3명이 OLD_WEEK 전부터 있던 그룹
	private String oldGroup() {
		String groupId = createGroup(saveUser(), 10);
		groupService.joinPublic(saveUser().getId(), groupId);
		groupService.joinPublic(saveUser().getId(), groupId);
		jdbcTemplate.update("update group_members set created_at = ? where group_id = ?",
			Timestamp.valueOf("2000-12-01 12:00:00"), groupId);
		return groupId;
	}

	/**
	 * 방장의 변경(change)을 커밋하기 직전에 순위 확정을 다른 스레드에서 출발시키고, 확정이 끝나거나 2초가 지나면 변경을 커밋한다.
	 * 확정이 그룹 행을 잠그고 집계하면 변경이 커밋될 때까지 기다렸다가 바뀐 상태를 읽고, 잠그지 않으면 옛 상태로 집계한다.
	 */
	private void finalizeWhileChanging(Runnable change) throws Exception {
		ExecutorService pool = Executors.newSingleThreadExecutor();
		try {
			Future<?> finalizing = transactionTemplate.execute(status -> {
				change.run();
				Future<?> f = pool.submit(() -> rankingService.finalizeWeek(OLD_WEEK));
				try {
					f.get(2, TimeUnit.SECONDS);
				} catch (java.util.concurrent.TimeoutException blockedByLock) {
					// 그룹 잠금에 막힘: 커밋하면 풀린다
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
				return f;
			});
			finalizing.get(20, TimeUnit.SECONDS);
		} finally {
			pool.shutdownNow();
		}
	}

	private List<String> storedStatus(String groupId) {
		return jdbcTemplate.queryForList("select status from group_weekly_rankings where week_start = ? and group_id = ?",
			String.class, Date.valueOf(OLD_WEEK), groupId);
	}

	@Test
	void 순위_확정_중에_방장이_순위_참여를_끄면_순위와_소식에_넣지_않는다() throws Exception {
		String groupId = oldGroup();

		finalizeWhileChanging(() -> jdbcTemplate.update("update study_groups set ranking_enabled = false where id = ?",
			groupId));

		assertThat(storedStatus(groupId)).containsExactly("RANKING_DISABLED");
		assertThat(jdbcTemplate.queryForObject("select count(*) from group_feed_items where group_id = ? "
			+ "and type = 'WEEKLY_RANK'", Integer.class, groupId)).isZero();
	}

	@Test
	void 순위_확정_중에_그룹이_지워져도_다른_그룹의_확정은_저장된다() throws Exception {
		String deleted = oldGroup();
		String other = oldGroup();

		finalizeWhileChanging(() -> jdbcTemplate.update("delete from study_groups where id = ?", deleted));

		assertThat(storedStatus(other)).containsExactly("RANKED");
		assertThat(storedStatus(deleted)).isEmpty();
	}
}
