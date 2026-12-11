package com.example.iknewit.auth.emailcode;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailCodeRepository extends JpaRepository<EmailCode, String> {

	/** (email, purpose) 행을 잠그고 읽는다. 같은 이메일·목적의 발송·확인이 한 번에 하나씩 처리된다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from EmailCode c where c.email = :email and c.purpose = :purpose")
	Optional<EmailCode> findForUpdate(@Param("email") String email, @Param("purpose") EmailCodePurpose purpose);

	/**
	 * 행이 없을 때만 첫 코드로 만든다. 동시에 두 요청이 처음 보내면 한쪽만 1을 받고, 다른 쪽은 0을 받아 잠금 조회로 넘어간다
	 * (예외로 처리하면 PostgreSQL에서 트랜잭션이 중단된다).
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = "insert into email_codes (id, email, purpose, code_hash, expires_at, failed_attempts, "
		+ "last_sent_at, window_started_at, sent_count, created_at) "
		+ "values (:id, :email, cast(:purpose as email_code_purpose), :codeHash, :expiresAt, 0, :now, :now, 1, :now) "
		+ "on conflict (email, purpose) do nothing", nativeQuery = true)
	int insertIfAbsent(@Param("id") String id, @Param("email") String email, @Param("purpose") String purpose,
		@Param("codeHash") String codeHash, @Param("expiresAt") Instant expiresAt, @Param("now") Instant now);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from EmailCode c where c.email = :email")
	int deleteAllByEmail(@Param("email") String email);

	/** 코드가 만료됐고 발송 윈도우도 끝난 행(더 이상 쓸모없는 행)을 지운다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from EmailCode c where c.expiresAt < :now and c.windowStartedAt < :windowCutoff")
	int deleteStale(@Param("now") Instant now, @Param("windowCutoff") Instant windowCutoff);
}
