package com.example.iknewit.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 일일 한도 컴포넌트의 단위 검증(DB 없이 가짜 JdbcTemplate). 실제 증가·동시성은 FreeChatDailyLimitTest가 본다.
 */
class FreeChatUsageLimiterTest {

	private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
	private final UserRepository userRepository = mock(UserRepository.class);

	private FreeChatUsageLimiter limiter(int dailyLimit) {
		return new FreeChatUsageLimiter(jdbcTemplate, userRepository, new FreeChatProperties(dailyLimit));
	}

	@Test
	void 되돌리기가_실패해도_예외를_던지지_않고_어떤_예약인지_로그로_남긴다() {
		Logger logger = (Logger) LoggerFactory.getLogger(FreeChatUsageLimiter.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			when(jdbcTemplate.update(anyString(), any(Object[].class))).thenThrow(new DataAccessResourceFailureException("DB 연결 끊김"));
			FreeChatUsageLimiter.Reservation reservation = new FreeChatUsageLimiter.Reservation("01HUSERID0000000000000000", LocalDate.of(2026, 12, 4));

			// 호출한 쪽이 이미 다른 오류를 전달하는 중이라, 되돌리기 실패가 그 오류를 가리면 안 된다
			assertThatCode(() -> limiter(30).release(reservation)).doesNotThrowAnyException();

			assertThat(appender.list).anySatisfy(event -> {
				assertThat(event.getLevel()).isEqualTo(Level.ERROR);
				// 운영에서 확인하고 바로잡을 수 있도록 사용자와 날짜를 남기고, 원인 예외의 메시지(내용을 담을 수 있다)는 남기지 않는다
				assertThat(event.getFormattedMessage()).contains("01HUSERID0000000000000000", "2026-12-04", "DataAccessResourceFailureException")
					.doesNotContain("DB 연결 끊김");
			});
		} finally {
			logger.detachAppender(appender);
		}
	}

	@Test
	void 한도를_끄면_DB를_건드리지_않고_예약도_없다() {
		assertThat(limiter(0).reserve("user-1")).isEmpty();
		assertThat(limiter(-5).reserve("user-1")).isEmpty();

		verify(jdbcTemplate, never()).update(anyString(), any(Object[].class));
		verify(userRepository, never()).findByIdAndDeletedAtIsNull(anyString());
	}

	@Test
	void 갱신된_행이_없으면_한도_초과로_거절한다() {
		User user = mock(User.class);
		when(user.getTimezone()).thenReturn("Asia/Seoul");
		when(userRepository.findByIdAndDeletedAtIsNull("user-1")).thenReturn(Optional.of(user));
		when(jdbcTemplate.update(anyString(), eq("user-1"), any(), eq(30))).thenReturn(0);

		assertThatThrownBy(() -> limiter(30).reserve("user-1"))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CHAT_DAILY_LIMIT_EXCEEDED));
	}

	@Test
	void 탈퇴한_사용자는_예약하지_못한다() {
		when(userRepository.findByIdAndDeletedAtIsNull("gone")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> limiter(30).reserve("gone"))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOKEN_INVALID));
		verify(jdbcTemplate, never()).update(anyString(), any(Object[].class));
	}
}
