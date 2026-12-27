package com.example.iknewit.user;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, String> {

	// soft delete된 계정은 제외하고 조회 (계정 복구용 조회는 별도 메서드로)
	boolean existsByEmailAndDeletedAtIsNull(String email);

	// 닉네임은 활성 계정 안에서 대소문자 구분 없이 유일하다(DB: uq_users_nickname_active)
	@Query("select count(u) > 0 from User u where lower(u.nickname) = lower(:nickname) and u.deletedAt is null")
	boolean existsActiveByNickname(@Param("nickname") String nickname);

	// 닉네임 변경용: 나를 뺀 활성 계정 중에 같은 닉네임(대소문자 무시)이 있는지. 나를 빼야 Kim → kim처럼 대소문자만 바꿀 수 있다
	@Query("select count(u) > 0 from User u where lower(u.nickname) = lower(:nickname) and u.deletedAt is null and u.id <> :userId")
	boolean existsActiveByNicknameExcept(@Param("nickname") String nickname, @Param("userId") String userId);

	Optional<User> findByEmailAndDeletedAtIsNull(String email);

	Optional<User> findByIdAndDeletedAtIsNull(String id);

	// 계정이 아직 활성인지만 확인할 때 (엔티티를 읽을 필요가 없는 경우)
	boolean existsByIdAndDeletedAtIsNull(String id);

	// 소셜 계정 조회 (provider + 제공자 측 사용자 ID)
	Optional<User> findByProviderAndProviderIdAndDeletedAtIsNull(AuthProvider provider, String providerId);

	/**
	 * 사용자 행을 잠그고(SELECT ... FOR UPDATE) 조회한다. 같은 사용자에 대한 비밀번호 재설정 작업
	 * (토큰 발급, 토큰으로 재설정)을 한 번에 하나씩 순서대로 처리하기 위한 용도다.
	 * 두 작업 모두 "사용자 행 → 토큰 행" 순서로 잠가야 서로 기다리다 교착(deadlock)에 빠지지 않는다.
	 * 트랜잭션 안에서 호출해야 하고, 트랜잭션이 끝날 때 잠금이 풀린다.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.email = :email and u.deletedAt is null")
	Optional<User> findByEmailForUpdate(@Param("email") String email);

	/**
	 * 잠금 없이 비밀번호 해시 문자열만 조회한다. 로그인의 1차 비밀번호 확인용이다.
	 * 엔티티가 아니라 값만 읽으므로 영속성 컨텍스트에 User가 남지 않아, 뒤이은 잠금 조회가 항상 DB의 최신 값을 읽는다.
	 * 계정이 없거나 비밀번호가 없는(소셜 전용) 계정이면 비어 있다.
	 */
	@Query("select u.passwordHash from User u where u.email = :email and u.deletedAt is null")
	Optional<String> findPasswordHashByEmail(@Param("email") String email);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.id = :id and u.deletedAt is null")
	Optional<User> findByIdForUpdate(@Param("id") String id);

	/**
	 * 새 이메일을 쓰는 다른 계정(활성, 또는 cutoff 이후에 탈퇴한 유예 계정)이 없을 때만 이메일을 바꾼다. 바꿨으면 1, 아니면 0.
	 * - 이메일 열만 고친다. 엔티티를 저장하면 모든 열을 쓰므로, 읽은 뒤에 다른 요청이 바꾼 닉네임·온보딩 상태를 되돌릴 수 있다
	 * - 활성과 유예를 한 문장에서 확인한다. 두 번에 나눠 조회하면 그 사이에 복구된 유예 계정을 둘 다 놓칠 수 있다
	 * 영속성 컨텍스트를 비우므로 호출한 뒤에는 사용자를 다시 조회해야 한다.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update User u set u.email = :email, u.updatedAt = :now where u.id = :id and u.deletedAt is null "
		+ "and not exists (select 1 from User o where o.email = :email and o.id <> :id "
		+ "and (o.deletedAt is null or o.deletedAt > :cutoff))")
	int changeEmailIfFree(@Param("id") String id, @Param("email") String email, @Param("cutoff") Instant cutoff,
		@Param("now") Instant now);

	// ---------- 탈퇴 유예(soft delete 후 30일) ----------

	/**
	 * 탈퇴 유예 중인 계정(삭제 시각이 cutoff 이후). cutoff는 "지금 - 유예 기간"이다. 유예 중에는 같은 이메일로 새로 가입할 수 없으므로
	 * 보통 1건이지만, 유예가 끝나 완전 삭제를 기다리는 옛 계정이 섞이지 않도록 cutoff로 거르고 가장 최근 것을 고른다.
	 */
	Optional<User> findFirstByEmailAndDeletedAtAfterOrderByDeletedAtDesc(String email, Instant cutoff);

	Optional<User> findFirstByProviderAndProviderIdAndDeletedAtAfterOrderByDeletedAtDesc(AuthProvider provider,
		String providerId, Instant cutoff);

	/** 복구 전 확인에 쓰는 유예 계정 값. 엔티티가 아니라 값만 읽어, 뒤이은 잠금 조회가 항상 DB의 최신 행을 읽게 한다. */
	interface PendingAccount {

		String getId();

		String getPasswordHash();

		Instant getDeletedAt();
	}

	/** 이메일의 탈퇴 유예 계정(가장 최근 탈퇴). 잠그지 않는다. */
	@Query("select u.id as id, u.passwordHash as passwordHash, u.deletedAt as deletedAt from User u "
		+ "where u.email = :email and u.deletedAt > :cutoff order by u.deletedAt desc")
	List<PendingAccount> findPendingAccounts(@Param("email") String email, @Param("cutoff") Instant cutoff,
		Pageable pageable);

	/** 탈퇴 여부와 상관없이 사용자 행을 잠그고 읽는다(복구가 잠근 뒤 최신 상태로 다시 확인하는 데 쓴다). */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.id = :id")
	Optional<User> findAnyByIdForUpdate(@Param("id") String id);

	/** 완전 삭제 대상 한 건(키셋 정렬 기준). */
	interface PurgeTarget {

		String getId();

		Instant getDeletedAt();
	}

	/** 유예가 끝나 완전히 지울 계정(삭제 시각이 cutoff 이전), 오래된 순. */
	@Query("select u.id as id, u.deletedAt as deletedAt from User u where u.deletedAt < :cutoff "
		+ "order by u.deletedAt asc, u.id asc")
	List<PurgeTarget> findPurgeTargets(@Param("cutoff") Instant cutoff, Pageable pageable);

	/** (afterDeletedAt, afterId) 다음부터의 완전 삭제 대상(키셋). */
	@Query("select u.id as id, u.deletedAt as deletedAt from User u where u.deletedAt < :cutoff "
		+ "and (u.deletedAt > :afterDeletedAt or (u.deletedAt = :afterDeletedAt and u.id > :afterId)) "
		+ "order by u.deletedAt asc, u.id asc")
	List<PurgeTarget> findPurgeTargetsAfter(@Param("cutoff") Instant cutoff,
		@Param("afterDeletedAt") Instant afterDeletedAt, @Param("afterId") String afterId, Pageable pageable);

	/** 완전 삭제 직전에 대상 행을 잠그고 다시 확인한다(그사이 복구됐으면 비어 있다). */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.id = :id and u.deletedAt < :cutoff")
	Optional<User> findPurgeTargetForUpdate(@Param("id") String id, @Param("cutoff") Instant cutoff);
}
