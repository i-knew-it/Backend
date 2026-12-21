package com.example.iknewit.group;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudyGroupRepository extends JpaRepository<StudyGroup, String> {

	// 그룹 단위 변경(가입·탈퇴·강퇴·방장 넘기기·수정·삭제)을 직렬화한다. 사용자 행을 함께 잠글 때는 항상 사용자 → 그룹 순서
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select g from StudyGroup g where g.id = :id")
	Optional<StudyGroup> findByIdForUpdate(@Param("id") String id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select g from StudyGroup g where g.inviteCode = :code")
	Optional<StudyGroup> findByInviteCodeForUpdate(@Param("code") String code);

	boolean existsByInviteCode(String inviteCode);

	// 멤버 행은 DB의 ON DELETE CASCADE로 함께 지워진다
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from StudyGroup g where g.id = :id")
	int deleteGroup(@Param("id") String id);
}
