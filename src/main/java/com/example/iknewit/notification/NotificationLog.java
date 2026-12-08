package com.example.iknewit.notification;

import com.example.iknewit.common.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 오늘의 질문 알림 발송 이력. 사용자당 하루 1건(UNIQUE(user_id, sent_date))이라 같은 날 두 번 보내지 않는다.
 * 행은 {@link NotificationLogRepository#insertIfAbsent}로만 넣는다(발송 전에 선점).
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "notification_logs")
public class NotificationLog {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "user_id", nullable = false, length = 26)
	private String userId;

	// 사용자 타임존 기준 날짜
	@Column(name = "sent_date", nullable = false)
	private LocalDate sentDate;

	@Column(name = "sent_at", nullable = false)
	private Instant sentAt;
}
