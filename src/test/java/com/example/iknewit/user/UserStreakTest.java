package com.example.iknewit.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.user.dto.StreakResponse;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class UserStreakTest {

	private static final LocalDate D = LocalDate.of(2026, 12, 10);

	private UserStreak newStreak() {
		return UserStreak.builder().userId("01HUSER").build();
	}

	// 지정한 날짜들에 차례로 학습한 상태를 만든다
	private UserStreak learned(LocalDate... dates) {
		UserStreak streak = newStreak();
		for (LocalDate date : dates) {
			streak.recordLearning(date);
		}
		return streak;
	}

	// ---------- 스트릭 규칙 ----------

	@Test
	void 처음_학습하면_1부터_시작한다() {
		UserStreak streak = learned(D);

		assertThat(streak.getCurrentStreak()).isEqualTo(1);
		assertThat(streak.getLongestStreak()).isEqualTo(1);
		assertThat(streak.getLastLearnedDate()).isEqualTo(D);
	}

	@Test
	void 바로_다음_날_학습하면_연속이_늘고_최장_기록도_갱신된다() {
		UserStreak streak = learned(D, D.plusDays(1), D.plusDays(2));

		assertThat(streak.getCurrentStreak()).isEqualTo(3);
		assertThat(streak.getLongestStreak()).isEqualTo(3);
		assertThat(streak.getLastLearnedDate()).isEqualTo(D.plusDays(2));
	}

	@Test
	void 같은_날_다시_학습해도_두_번_세지_않는다() {
		UserStreak streak = learned(D, D);

		assertThat(streak.getCurrentStreak()).isEqualTo(1);
		assertThat(streak.getLongestStreak()).isEqualTo(1);
	}

	@Test
	void 하루를_건너뛰면_1부터_다시_시작하지만_최장_기록은_유지한다() {
		UserStreak streak = learned(D, D.plusDays(1), D.plusDays(2), D.plusDays(4));

		assertThat(streak.getCurrentStreak()).isEqualTo(1);
		assertThat(streak.getLongestStreak()).isEqualTo(3);
		assertThat(streak.getLastLearnedDate()).isEqualTo(D.plusDays(4));
	}

	@Test
	void 마지막_학습일보다_이전_날은_반영하지_않는다() {
		UserStreak streak = learned(D.plusDays(3));

		// 나중에 이미 지난 날의 답변을 뒤늦게 완료해도 스트릭이 거꾸로 가거나 늘지 않는다
		streak.recordLearning(D.plusDays(2));
		streak.recordLearning(D);

		assertThat(streak.getCurrentStreak()).isEqualTo(1);
		assertThat(streak.getLongestStreak()).isEqualTo(1);
		assertThat(streak.getLastLearnedDate()).isEqualTo(D.plusDays(3));
	}

	@Test
	void 월과_연이_바뀌어도_연속이다() {
		UserStreak streak = learned(LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1));

		assertThat(streak.getCurrentStreak()).isEqualTo(2);
	}

	// ---------- 보여 줄 때의 값 (StreakResponse) ----------

	@Test
	void 학습한_적이_없으면_모두_0이다() {
		StreakResponse response = StreakResponse.of(newStreak(), D);

		assertThat(response).isEqualTo(new StreakResponse(0, 0, false));
		assertThat(StreakResponse.empty()).isEqualTo(new StreakResponse(0, 0, false));
	}

	@Test
	void 오늘_학습했으면_연속이_보이고_learnedToday가_true다() {
		UserStreak streak = learned(D.minusDays(2), D.minusDays(1), D);

		assertThat(StreakResponse.of(streak, D)).isEqualTo(new StreakResponse(3, 3, true));
	}

	@Test
	void 어제까지_학습했으면_연속은_유지되고_learnedToday는_false다() {
		UserStreak streak = learned(D.minusDays(3), D.minusDays(2), D.minusDays(1));

		assertThat(StreakResponse.of(streak, D)).isEqualTo(new StreakResponse(3, 3, false));
	}

	@Test
	void 하루_넘게_쉬었으면_현재_연속은_0으로_보이고_최장_기록은_남는다() {
		UserStreak streak = learned(D.minusDays(5), D.minusDays(4), D.minusDays(3), D.minusDays(2));

		StreakResponse response = StreakResponse.of(streak, D);

		assertThat(response).isEqualTo(new StreakResponse(0, 4, false));
		// 보여 줄 때만 0으로 보고 저장된 값은 건드리지 않는다
		assertThat(streak.getCurrentStreak()).isEqualTo(4);
	}
}
