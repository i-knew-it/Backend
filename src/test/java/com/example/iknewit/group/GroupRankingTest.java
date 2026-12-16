package com.example.iknewit.group;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.group.GroupRankingRepository.GroupScore;
import com.example.iknewit.group.GroupRankingRepository.RankedGroup;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

// 순위 매기기 규칙(공동 순위, 같은 참여율 안의 순서, 빠지는 그룹)만 DB 없이 확인한다
class GroupRankingTest {

	private static GroupScore score(String id, int members, int learned, int total) {
		return new GroupScore(id, id, "PUBLIC", true, members, learned, total);
	}

	@Test
	void 참여율이_같으면_공동_순위이고_다음_순위는_건너뛴다() {
		List<RankedGroup> ranked = GroupRankingService.rank(List.of(
			score("A", 3, 6, 9),   // 2/3
			score("B", 4, 8, 12),  // 2/3, 학습한 칸이 많아 A보다 먼저
			score("C", 3, 9, 9),   // 1
			score("D", 3, 1, 9)));
		assertThat(ranked).extracting(RankedGroup::groupId).containsExactly("C", "B", "A", "D");
		assertThat(ranked).extracting(RankedGroup::rank).containsExactly(1, 2, 2, 4);
	}

	@Test
	void 반올림하면_같아_보여도_분수가_다르면_순위가_다르다() {
		// 2/3(0.6667)과 667/1000(0.667)은 둘째 자리로는 같지만 순위는 갈린다
		List<RankedGroup> ranked = GroupRankingService.rank(List.of(score("A", 3, 2, 3), score("B", 3, 667, 1000)));
		assertThat(ranked).extracting(RankedGroup::groupId).containsExactly("B", "A");
		assertThat(ranked).extracting(RankedGroup::rank).containsExactly(1, 2);
	}

	@Test
	void 순위_참여를_끈_그룹과_멤버_3명_미만_그룹은_순위_없이_뒤에_온다() {
		List<RankedGroup> ranked = GroupRankingService.rank(List.of(
			new GroupScore("OFF", "OFF", "PUBLIC", false, 2, 9, 9),
			score("SMALL", 2, 6, 6),
			score("A", 3, 0, 9)));
		assertThat(ranked).extracting(RankedGroup::groupId).containsExactly("A", "OFF", "SMALL");
		assertThat(ranked).extracting(RankedGroup::status).containsExactly(GroupRankingStatus.RANKED,
			GroupRankingStatus.RANKING_DISABLED, GroupRankingStatus.NOT_ENOUGH_MEMBERS);
		assertThat(ranked.get(1).rank()).isNull();
	}

	@Test
	void 주는_월요일에_시작한다() {
		assertThat(GroupRankingService.weekStartOf(LocalDate.of(2026, 12, 14))).isEqualTo(LocalDate.of(2026, 12, 14));
		assertThat(GroupRankingService.weekStartOf(LocalDate.of(2026, 12, 20))).isEqualTo(LocalDate.of(2026, 12, 14));
		assertThat(GroupRankingService.weekStartOf(LocalDate.of(2026, 12, 21))).isEqualTo(LocalDate.of(2026, 12, 21));
	}
}
