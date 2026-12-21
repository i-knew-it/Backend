package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class NotificationSchedulerPropertiesTest {

	@Test
	void 윈도우가_1초_미만이면_거부한다() {
		// 쿼리에는 초 단위로 넘기므로 0.5초는 0초가 되어 알림이 조용히 멈춘다
		assertThatThrownBy(() -> new NotificationSchedulerProperties(Duration.ofMillis(500), 200))
			.isInstanceOf(IllegalStateException.class).hasMessageContaining("catch-up-window");
		assertThatThrownBy(() -> new NotificationSchedulerProperties(Duration.ZERO, 200))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new NotificationSchedulerProperties(Duration.ofSeconds(-5), 200))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new NotificationSchedulerProperties(null, 200))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void 윈도우_1초_이상과_기본값은_허용한다() {
		assertThat(new NotificationSchedulerProperties(Duration.ofSeconds(1), 200).catchUpWindow().toSeconds()).isEqualTo(1);
		assertThat(new NotificationSchedulerProperties(Duration.ofMinutes(30), 200).catchUpWindow().toSeconds())
			.isEqualTo(1800);
	}

	@Test
	void 페이지_크기가_양수가_아니면_거부한다() {
		assertThatThrownBy(() -> new NotificationSchedulerProperties(Duration.ofMinutes(30), 0))
			.isInstanceOf(IllegalStateException.class).hasMessageContaining("batch-size");
	}
}
