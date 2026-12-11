package com.example.iknewit.user;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 유예 규칙. 탈퇴하면 deleted_at을 찍고 유예 기간(기본 30일) 동안은 복구할 수 있다. 유예가 끝나면 완전 삭제 스케줄러가
 * 데이터를 지운다. "유예 중"은 deleted_at이 (지금 - 유예 기간)보다 뒤인 계정이다.
 */
@Component
public class AccountDeletionPolicy {

	private final Duration gracePeriod;

	public AccountDeletionPolicy(@Value("${account.deletion.grace-period:P30D}") Duration gracePeriod) {
		if (gracePeriod == null || gracePeriod.isZero() || gracePeriod.isNegative()) {
			throw new IllegalStateException("account.deletion.grace-period는 양수여야 합니다.");
		}
		this.gracePeriod = gracePeriod;
	}

	/** 이 시각보다 뒤에 탈퇴한 계정은 아직 복구할 수 있다(그 이전이면 완전 삭제 대상). */
	public Instant cutoff(Instant now) {
		return now.minus(gracePeriod);
	}

	/** 복구할 수 있는 마지막 날짜(사용자 타임존 기준). */
	public LocalDate restorableUntil(User user) {
		return user.getDeletedAt().plus(gracePeriod).atZone(ZoneId.of(user.getTimezone())).toLocalDate();
	}

	/** 유예 중인 계정으로 로그인·가입하려 할 때의 409. 메시지에 복구할 수 있는 마지막 날짜를 넣는다. */
	public ApiException pendingDeletion(User user) {
		return new ApiException(ErrorCode.ACCOUNT_PENDING_DELETION,
			"탈퇴 처리 중인 계정입니다. " + restorableUntil(user) + "까지 복구할 수 있습니다.");
	}
}
