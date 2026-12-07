package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 실제로 커밋해서 서로 다른 트랜잭션의 겹침을 검증한다(롤백 테스트로는 만들 수 없다). 만든 데이터는 finally에서 지운다.
// NotificationApiTest·NotificationSchedulerTest와 같은 구성(가짜 빈, 같은 속성)이라 스프링 컨텍스트를 공유한다
@SpringBootTest(properties = {"spring.datasource.hikari.maximum-pool-size=5", "spring.datasource.hikari.minimum-idle=1"})
@AutoConfigureMockMvc
class NotificationConcurrencyTest {

	// 동시 작업을 기다리는 최대 시간. 넘으면 멈춘 것으로 보고 실패시킨다
	private static final long TIMEOUT_SECONDS = 10;

	@Autowired
	UserRepository userRepository;
	@Autowired
	UserNotificationSettingRepository settingRepository;
	@Autowired
	UserFcmTokenRepository tokenRepository;
	@Autowired
	PlatformTransactionManager transactionManager;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@MockitoBean
	PushSender pushSender;

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("c-" + UUID.randomUUID() + "@example.com")
			.passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("동시"))
			.provider(AuthProvider.EMAIL)
			.timezone("Asia/Seoul")
			.build());
	}

	private void cleanUp(String... userIds) {
		for (String userId : userIds) {
			jdbcTemplate.update("delete from user_fcm_tokens where user_id = ?", userId);
			jdbcTemplate.update("delete from user_notification_settings where user_id = ?", userId);
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
	}

	@Test
	void 동시에_다른_항목을_바꿔도_서로의_변경을_되돌리지_않는다() throws Exception {
		User user = saveUser();
		try {
			settingRepository.saveAndFlush(UserNotificationSetting.builder()
				.userId(user.getId()).notifyAt(LocalTime.of(9, 0)).enabled(true).build());

			TransactionTemplate tx = new TransactionTemplate(transactionManager);
			CountDownLatch bothLoaded = new CountDownLatch(2);
			ExecutorService executor = Executors.newFixedThreadPool(2);
			try {
				Future<?> disable = executor.submit(() -> tx.executeWithoutResult(status -> {
					UserNotificationSetting setting = settingRepository.findByUserId(user.getId()).orElseThrow();
					awaitBoth(bothLoaded);
					setting.change(false, null);
				}));
				Future<?> moveTime = executor.submit(() -> tx.executeWithoutResult(status -> {
					UserNotificationSetting setting = settingRepository.findByUserId(user.getId()).orElseThrow();
					awaitBoth(bothLoaded);
					setting.change(null, LocalTime.of(21, 30));
				}));
				// 한 작업이 예외로 죽으면 다른 작업은 래치에서 제한 시간까지만 기다리고, 예외는 여기로 전달된다
				disable.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
				moveTime.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			} finally {
				executor.shutdownNow();
			}

			// 둘 다 같은 옛 값을 읽은 뒤 서로 다른 항목을 바꿨다. 전체 컬럼 UPDATE였다면 늦게 커밋한 쪽이 상대 항목을 옛 값으로 되돌린다
			UserNotificationSetting result = settingRepository.findByUserId(user.getId()).orElseThrow();
			assertThat(result.isEnabled()).isFalse();
			assertThat(result.getNotifyAt()).isEqualTo(LocalTime.of(21, 30));
		} finally {
			cleanUp(user.getId());
		}
	}

	private static void awaitBoth(CountDownLatch latch) {
		latch.countDown();
		try {
			// 상대 작업이 먼저 죽어서 래치가 영영 안 풀려도 제한 시간 뒤에는 실패로 끝난다
			if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				throw new IllegalStateException("상대 작업이 제한 시간 안에 읽기를 끝내지 못했습니다.");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("대기 중 중단되었습니다.", e);
		}
	}

	@Test
	void 초과_토큰_삭제는_다른_사용자에게_옮겨간_토큰을_지우지_않는다() {
		User owner = saveUser();
		User other = saveUser();
		try {
			String mine = "tok-" + UUID.randomUUID();
			String movedToOther = "tok-" + UUID.randomUUID();
			tokenRepository.saveAndFlush(UserFcmToken.builder().userId(owner.getId()).token(mine).build());
			// 정리 대상으로 골랐던 토큰이 그사이 다른 계정(같은 기기에 로그인)의 것이 되었다
			tokenRepository.saveAndFlush(UserFcmToken.builder().userId(other.getId()).token(movedToOther).build());

			int deleted = tokenRepository.deleteByUserIdAndTokens(owner.getId(), List.of(mine, movedToOther));

			assertThat(deleted).isEqualTo(1);
			assertThat(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(owner.getId())).isEmpty();
			assertThat(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc(other.getId()))
				.extracting(UserFcmToken::getToken).containsExactly(movedToOther);
		} finally {
			cleanUp(owner.getId(), other.getId());
		}
	}
}
