package com.example.iknewit.notification;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, String> {

	/**
	 * 그날의 발송을 선점한다. 이미 있으면(UNIQUE 충돌) 예외가 아니라 0행으로 끝나므로, 1이 돌아온 쪽만 발송한다.
	 * 예외로 처리하면 PostgreSQL에서 실패한 INSERT가 트랜잭션을 중단시킨다. 호출마다 자기 트랜잭션으로 바로 커밋되어
	 * 동시에 온 다른 처리가 같은 사용자를 선점하지 못한다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = "insert into notification_logs (id, user_id, sent_date, sent_at) "
		+ "values (:id, :userId, :sentDate, :sentAt) on conflict (user_id, sent_date) do nothing", nativeQuery = true)
	int insertIfAbsent(@Param("id") String id, @Param("userId") String userId,
		@Param("sentDate") LocalDate sentDate, @Param("sentAt") Instant sentAt);

	/**
	 * 선점을 풀어서 다음 주기에 다시 시도할 수 있게 한다(전 토큰 발송이 실패한 경우).
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from NotificationLog l where l.userId = :userId and l.sentDate = :sentDate")
	int release(@Param("userId") String userId, @Param("sentDate") LocalDate sentDate);

	boolean existsByUserIdAndSentDate(String userId, LocalDate sentDate);
}
