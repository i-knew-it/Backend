package com.example.iknewit.chat;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 자유 채팅의 일일 사용 한도. AI를 부르기 **전에** 오늘 횟수를 예약하고, 한도를 넘었으면 AI를 부르지 않고 거절한다.
 * 사용량 로그는 호출이 끝난 뒤에 쌓여서 한도로 쓸 수 없고, 실패하거나 버려진 호출도 토큰을 쓸 수 있어서
 * (AI를 부른 뒤의 실패는 되돌리지 않는다) 예약 방식으로 센다. AI를 부르기 전에 거절된 요청(진행 중인 스트림이 있어서 429,
 * 서버 전체의 동시 스트림 한도 초과 503)은 AI를 부르지 않았으므로 {@link #release}로 되돌린다. 예약은 사용자의 스트림 슬롯을
 * 얻은 직후에 일어나므로({@code ChatStreamer.Admission}) 진행 중인 스트림 때문에 거절될 요청은 예약하지 않는다.
 *
 * 증가는 한 번의 {@code INSERT ... ON CONFLICT DO UPDATE ... WHERE count < 한도}라서 동시에 여러 요청이 와도 한도를
 * 넘지 못하고, 서버를 재시작해도 횟수가 유지된다(메모리 기준인 로그인 제한과 다르다). JdbcTemplate을 트랜잭션 없이
 * 쓰므로 각 호출이 바로 커밋되어, 이후 스트림의 성공·실패와 무관하게 예약이 남는다.
 * 날짜는 사용자 타임존 기준이다.
 */
@Component
public class FreeChatUsageLimiter {

	/** 예약한 횟수. 되돌릴 때 같은 날짜의 행을 찾는 데 쓴다. */
	public record Reservation(String userId, LocalDate date) {
	}

	private static final Logger log = LoggerFactory.getLogger(FreeChatUsageLimiter.class);

	private final JdbcTemplate jdbcTemplate;
	private final UserRepository userRepository;
	private final FreeChatProperties properties;

	public FreeChatUsageLimiter(JdbcTemplate jdbcTemplate, UserRepository userRepository, FreeChatProperties properties) {
		this.jdbcTemplate = jdbcTemplate;
		this.userRepository = userRepository;
		this.properties = properties;
	}

	/**
	 * 오늘 횟수를 하나 예약한다. 한도를 넘었으면 429 CHAT_DAILY_LIMIT_EXCEEDED. 한도를 끈 설정이면 아무것도 하지 않고
	 * 비어 있는 값을 돌려준다(되돌릴 것도 없다).
	 */
	public Optional<Reservation> reserve(String userId) {
		if (!properties.limitEnabled()) {
			return Optional.empty();
		}
		User user = userRepository.findByIdAndDeletedAtIsNull(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		LocalDate today = LocalDate.now(ZoneId.of(user.getTimezone()));
		int updated = jdbcTemplate.update("""
			INSERT INTO free_chat_daily_usage (user_id, usage_date, request_count) VALUES (?, ?, 1)
			ON CONFLICT (user_id, usage_date) DO UPDATE SET request_count = free_chat_daily_usage.request_count + 1
			WHERE free_chat_daily_usage.request_count < ?""", userId, Date.valueOf(today), properties.dailyLimit());
		// 한도에 이미 닿았으면 갱신 조건이 거짓이라 0행이다
		if (updated == 0) {
			throw new ApiException(ErrorCode.CHAT_DAILY_LIMIT_EXCEEDED);
		}
		return Optional.of(new Reservation(userId, today));
	}

	/**
	 * AI를 부르기 전에 거절된 요청의 예약을 되돌린다. 되돌리기가 실패해도 예외를 던지지 않고(호출한 쪽이 이미 다른 오류를
	 * 전달하는 중이다) 어떤 예약을 되돌리지 못했는지 로그로 남긴다. 되돌렸는지 불확실한 채로 카운터를 다시 줄이면 사용하지
	 * 않은 횟수를 만들어 낼 수 있어서 자동으로 복구하지는 않는다: 어긋나도 그날 한도가 조금 줄 뿐이고, 로그의 사용자와
	 * 날짜로 운영에서 확인해 바로잡을 수 있다.
	 */
	public void release(Reservation reservation) {
		try {
			jdbcTemplate.update("UPDATE free_chat_daily_usage SET request_count = request_count - 1 "
				+ "WHERE user_id = ? AND usage_date = ? AND request_count > 0", reservation.userId(),
				Date.valueOf(reservation.date()));
		} catch (RuntimeException e) {
			log.error("자유 채팅 일일 횟수 예약을 되돌리지 못했습니다(그날 횟수가 하나 더 쓰인 것으로 남는다): userId={}, date={}, error={}",
				reservation.userId(), reservation.date(), e.getClass().getSimpleName());
		}
	}
}
