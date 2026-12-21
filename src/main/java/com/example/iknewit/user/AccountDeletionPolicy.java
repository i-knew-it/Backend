package com.example.iknewit.user;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 유예 규칙. 탈퇴하면 deleted_at을 찍고 유예 기간(기본 30일) 동안은 복구할 수 있다. 유예가 끝나면 완전 삭제 스케줄러가
 * 데이터를 지운다. "유예 중"은 deleted_at이 (지금 - 유예 기간)보다 뒤인 계정이다.
 */
@Component
public class AccountDeletionPolicy {

	private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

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

	/** 이 시각 전까지 복구할 수 있다(탈퇴 시각 + 유예 기간). 이 시각부터는 완전 삭제 대상이다. */
	public Instant restoreDeadline(Instant deletedAt) {
		return deletedAt.plus(gracePeriod);
	}

	/**
	 * 사람이 읽는 복구 기한: 사용자 타임존의 날짜·시각과 시간대 이름(예: "2027-01-10 10:00 (Asia/Seoul)").
	 * 날짜만 보여주면 그날 오후에 시도했다가 이미 지난 시각이라 실패할 수 있어서 시각까지 적는다.
	 * 분 아래는 버려서 실제 기한보다 늦은 시각을 보여주지 않는다.
	 */
	public String describeDeadline(Instant deletedAt, String timezone) {
		ZonedDateTime deadline = restoreDeadline(deletedAt).atZone(ZoneId.of(timezone)).truncatedTo(ChronoUnit.MINUTES);
		return DISPLAY.format(deadline) + " (" + timezone + ")";
	}

	public PendingDeletionException pendingDeletion(User user) {
		return pendingDeletion(user.getDeletedAt(), user.getTimezone());
	}

	/** 유예 중인 계정으로 로그인·가입하려 할 때의 409. 메시지와 리다이렉트용 값에 복구 기한을 넣는다. */
	public PendingDeletionException pendingDeletion(Instant deletedAt, String timezone) {
		return new PendingDeletionException(
			"탈퇴 처리 중인 계정입니다. " + describeDeadline(deletedAt, timezone) + "까지 복구할 수 있습니다.",
			restoreDeadline(deletedAt).truncatedTo(ChronoUnit.SECONDS));
	}
}
