package com.example.iknewit.notification;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UserFcmTokenRepository extends JpaRepository<UserFcmToken, String> {

	// 가장 오래전에 등록·갱신된 것부터(같으면 ULID 순). 사용자당 5개를 넘으면 앞에서부터 지운다
	List<UserFcmToken> findByUserIdOrderByUpdatedAtAscIdAsc(String userId);

	/**
	 * 토큰을 등록한다. 이미 있는 토큰이면(다른 사용자가 쓰던 기기 포함) 소유자와 기기 정보를 바꾸고 갱신 시각을 올린다.
	 * 한 번의 UPSERT라 같은 토큰을 동시에 등록해도 UNIQUE 위반 없이 끝난다.
	 * 시각은 트랜잭션 시작 시각(now())이 아니라 실제 시각(clock_timestamp())이라 "가장 최근에 등록한 기기"의 순서가 정확하다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = "insert into user_fcm_tokens (id, user_id, token, device_info, created_at, updated_at) "
		+ "values (:id, :userId, :token, :deviceInfo, clock_timestamp(), clock_timestamp()) "
		+ "on conflict (token) do update set user_id = excluded.user_id, device_info = excluded.device_info, "
		+ "updated_at = clock_timestamp()", nativeQuery = true)
	int upsert(@Param("id") String id, @Param("userId") String userId, @Param("token") String token,
		@Param("deviceInfo") String deviceInfo);

	// 초과분 정리와 만료 토큰 삭제용. 소유자 조건이 없으면 그사이 다른 계정으로 옮겨간 토큰까지 지운다
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from UserFcmToken t where t.userId = :userId and t.token in :tokens")
	int deleteByUserIdAndTokens(@Param("userId") String userId, @Param("tokens") Collection<String> tokens);

	// 탈퇴할 때 그 사용자의 모든 기기 토큰을 지워 알림이 더 가지 않게 한다
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from UserFcmToken t where t.userId = :userId")
	int deleteAllByUserId(@Param("userId") String userId);
}
