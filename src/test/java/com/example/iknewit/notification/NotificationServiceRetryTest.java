package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.iknewit.notification.dto.FcmTokenRequest;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

// DB 없이 토큰 등록의 교착 재시도만 검증한다(저장소와 트랜잭션 관리자는 가짜). 실제 교착은 만들기 어렵다.
// 소유자 조건·5개 제한은 NotificationApiTest·NotificationConcurrencyTest가 실제 DB로 검증한다
class NotificationServiceRetryTest {

	private final UserRepository userRepository = mock(UserRepository.class);
	private final UserFcmTokenRepository tokenRepository = mock(UserFcmTokenRepository.class);
	private final UserNotificationSettingRepository settingRepository = mock(UserNotificationSettingRepository.class);
	private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
	private NotificationService service;

	@BeforeEach
	void setUp() {
		when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
		when(userRepository.findByIdForUpdate("user-1")).thenReturn(Optional.of(mock(User.class)));
		when(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc("user-1")).thenReturn(List.of());
		service = new NotificationService(userRepository, tokenRepository, settingRepository, transactionManager);
	}

	private void register() {
		service.registerToken("user-1", new FcmTokenRequest("token-1", "기기"));
	}

	@Test
	void 교착으로_중단되면_등록_전체를_새_트랜잭션으로_다시_시도한다() {
		when(tokenRepository.upsert(anyString(), any(), any(), any()))
			.thenThrow(new CannotAcquireLockException("deadlock detected"))
			.thenReturn(1);

		register();

		// 중단된 트랜잭션 안에서 이어가지 않고 새 트랜잭션에서 사용자 행 잠금부터 다시 한다
		verify(transactionManager, times(2)).getTransaction(any());
		verify(userRepository, times(2)).findByIdForUpdate("user-1");
		verify(tokenRepository, times(2)).upsert(anyString(), any(), any(), any());
	}

	@Test
	void 교착이_계속되면_최대_세_번까지만_시도하고_예외를_그대로_던진다() {
		when(tokenRepository.upsert(anyString(), any(), any(), any()))
			.thenThrow(new CannotAcquireLockException("deadlock detected"));

		assertThatThrownBy(this::register).isInstanceOf(CannotAcquireLockException.class);

		verify(tokenRepository, times(NotificationService.MAX_REGISTER_ATTEMPTS)).upsert(anyString(), any(), any(), any());
	}

	@Test
	void 교착이_아닌_오류는_다시_시도하지_않는다() {
		when(tokenRepository.upsert(anyString(), any(), any(), any())).thenThrow(new IllegalStateException("DB 오류"));

		assertThatThrownBy(this::register).isInstanceOf(IllegalStateException.class);

		verify(tokenRepository, times(1)).upsert(anyString(), any(), any(), any());
	}

	@Test
	void 한_번에_성공하면_다시_시도하지_않는다() {
		when(tokenRepository.upsert(anyString(), any(), any(), any())).thenReturn(1);

		register();

		verify(tokenRepository, times(1)).upsert(anyString(), any(), any(), any());
	}
}
