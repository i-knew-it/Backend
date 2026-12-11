package com.example.iknewit.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.iknewit.auth.emailcode.EmailCodeRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

// 완전 삭제 순회 규칙만 확인한다(DB 없음). 실제 삭제는 AccountDeletionApiTest가 확인한다
class AccountPurgeSchedulerTest {

	private record Target(String getId, Instant getDeletedAt) implements UserRepository.PurgeTarget {
	}

	private static List<UserRepository.PurgeTarget> targets(int from, int count) {
		List<UserRepository.PurgeTarget> result = new ArrayList<>();
		for (int i = from; i < from + count; i++) {
			result.add(new Target("user-%03d".formatted(i), Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i)));
		}
		return result;
	}

	@Test
	void 가장_오래된_한_배치가_모두_실패해도_같은_실행에서_뒤의_계정을_계속_지운다() {
		AccountPurgeService service = mock(AccountPurgeService.class);
		List<UserRepository.PurgeTarget> first = targets(0, AccountPurgeScheduler.BATCH_SIZE);
		List<UserRepository.PurgeTarget> second = targets(AccountPurgeScheduler.BATCH_SIZE, 3);
		when(service.findTargets(any(), anyInt())).thenReturn(first);
		when(service.findTargetsAfter(any(), eq(first.get(first.size() - 1)), anyInt())).thenReturn(second);
		// 첫 배치의 계정은 모두 실패(예: 외래키 위반), 다음 배치는 성공
		when(service.purge(anyString(), any())).thenAnswer(call -> {
			String id = call.getArgument(0);
			if (first.stream().anyMatch(target -> target.getId().equals(id))) {
				throw new IllegalStateException("삭제 실패");
			}
			return true;
		});
		AccountPurgeScheduler scheduler = new AccountPurgeScheduler(service,
			new AccountDeletionPolicy(Duration.ofDays(30)), mock(EmailCodeRepository.class));

		assertThat(scheduler.run(Instant.parse("2026-12-11T00:00:00Z"))).isEqualTo(3);
	}
}
