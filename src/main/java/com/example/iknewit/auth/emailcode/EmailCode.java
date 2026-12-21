package com.example.iknewit.auth.emailcode;

import com.example.iknewit.common.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

/**
 * 메일 확인 코드 1건((email, purpose)당 1행). 새로 보내면 같은 행의 코드를 바꾼다. 행은 처음에 네이티브 INSERT로 만들고
 * (EmailCodeRepository.insertIfAbsent) 이후에는 잠금 조회한 엔티티를 고친다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "email_codes")
public class EmailCode {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	@Column(nullable = false, length = 255)
	private String email;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(nullable = false, columnDefinition = "email_code_purpose")
	private EmailCodePurpose purpose;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "code_hash", nullable = false, length = 64)
	private String codeHash;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "failed_attempts", nullable = false)
	private int failedAttempts;

	@Column(name = "last_sent_at", nullable = false)
	private Instant lastSentAt;

	@Column(name = "window_started_at", nullable = false)
	private Instant windowStartedAt;

	@Column(name = "sent_count", nullable = false)
	private int sentCount;

	// 시간당 발송 횟수 윈도우가 지났으면 새 윈도우를 시작한다
	void startWindowIfExpired(Instant now, java.time.Duration window) {
		if (!windowStartedAt.plus(window).isAfter(now)) {
			this.windowStartedAt = now;
			this.sentCount = 0;
		}
	}

	// 새 코드로 바꾼다. 이전 코드는 쓸 수 없게 되고 틀린 횟수도 처음부터다
	void reissue(String codeHash, Instant expiresAt, Instant now) {
		this.codeHash = codeHash;
		this.expiresAt = expiresAt;
		this.failedAttempts = 0;
		this.lastSentAt = now;
		this.sentCount++;
	}

	void recordFailure() {
		this.failedAttempts++;
	}

	// 맞은 코드를 다시 쓸 수 없게 만든다. 발송 이력(재발송 간격·시간당 횟수)은 남기려고 행은 지우지 않는다
	void consume(Instant now) {
		this.expiresAt = now;
	}
}
