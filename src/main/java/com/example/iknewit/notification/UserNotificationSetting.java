package com.example.iknewit.notification;

import com.example.iknewit.common.BaseTimeEntity;
import com.example.iknewit.common.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
// 바뀐 컬럼만 UPDATE한다. 전체 컬럼을 쓰면 enabled와 notifyAt을 동시에 바꾼 요청이 서로의 항목을 옛 값으로 되돌린다
@DynamicUpdate
@Table(name = "user_notification_settings")
public class UserNotificationSetting extends BaseTimeEntity {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "user_id", nullable = false, unique = true, length = 26)
	private String userId;

	@Column(nullable = false)
	private boolean enabled;

	// 알림 시각 (사용자 로컬 시간 기준)
	@Column(name = "notify_at", nullable = false)
	private LocalTime notifyAt;

	@Builder
	private UserNotificationSetting(String userId, LocalTime notifyAt, boolean enabled) {
		this.userId = userId;
		this.notifyAt = notifyAt;
		this.enabled = enabled;
	}

	// 값이 있는 항목만 바꾼다. 알림 시각은 분 단위로 다룬다(초는 버린다)
	public void change(Boolean enabled, LocalTime notifyAt) {
		if (enabled != null) {
			this.enabled = enabled;
		}
		if (notifyAt != null) {
			this.notifyAt = notifyAt.truncatedTo(ChronoUnit.MINUTES);
		}
	}
}
