package com.example.iknewit.user;

import com.example.iknewit.common.BaseTimeEntity;
import com.example.iknewit.common.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "user_streaks")
public class UserStreak extends BaseTimeEntity {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "user_id", nullable = false, unique = true, length = 26)
	private String userId;

	@Column(name = "current_streak", nullable = false)
	private int currentStreak;

	@Column(name = "longest_streak", nullable = false)
	private int longestStreak;

	// 마지막 학습 완료일 (사용자 타임존 기준)
	@Column(name = "last_learned_date")
	private LocalDate lastLearnedDate;

	@Builder
	private UserStreak(String userId) {
		this.userId = userId;
		this.currentStreak = 0;
		this.longestStreak = 0;
	}

	/**
	 * 학습한 날(답변일, 사용자 타임존 기준)을 반영한다.
	 * - 마지막 학습일이 없거나 하루보다 더 지났으면 1부터 다시 시작, 마지막 학습일의 바로 다음 날이면 +1
	 * - 이미 반영된 날(같은 날)이거나 마지막 학습일보다 이전 날이면 바꾸지 않는다(스트릭이 거꾸로 가거나 같은 날이 두 번 세지지 않게)
	 * - 최장 기록(longest)은 현재 기록이 넘을 때 갱신한다
	 */
	public void recordLearning(LocalDate learnedDate) {
		if (lastLearnedDate != null && !learnedDate.isAfter(lastLearnedDate)) {
			return;
		}
		if (lastLearnedDate != null && learnedDate.equals(lastLearnedDate.plusDays(1))) {
			currentStreak++;
		} else {
			currentStreak = 1;
		}
		longestStreak = Math.max(longestStreak, currentStreak);
		lastLearnedDate = learnedDate;
	}
}
