package com.example.iknewit.group;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupMemberRepository extends JpaRepository<GroupMember, String> {

	Optional<GroupMember> findByGroupIdAndUserId(String groupId, String userId);

	boolean existsByGroupIdAndUserId(String groupId, String userId);

	long countByUserId(String userId);

	long countByUserIdAndRole(String userId, GroupRole role);

	// 역할만 값으로 읽는다(영속성 컨텍스트에 남은 옛 엔티티가 아니라 DB의 최신 값을 보게)
	@Query("select m.role from GroupMember m where m.groupId = :groupId and m.userId = :userId")
	Optional<GroupRole> findRole(@Param("groupId") String groupId, @Param("userId") String userId);

	// 그룹 id 순으로 준다: 여러 그룹을 차례로 잠글 때 순서를 같게 해서 두 탈퇴 처리가 서로 기다리는 교착을 막는다
	@Query("select m.groupId from GroupMember m where m.userId = :userId order by m.groupId")
	List<String> findGroupIdsByUserId(@Param("userId") String userId);

	// 탈퇴 유예 중인 사용자는 멤버 수·목록에서 뺀다(복구하면 다시 보인다)
	@Query("select count(m) from GroupMember m, User u where u.id = m.userId and u.deletedAt is null and m.groupId = :groupId")
	long countActiveMembers(@Param("groupId") String groupId);

	@Query("select m.groupId, count(m) from GroupMember m, User u "
		+ "where u.id = m.userId and u.deletedAt is null and m.groupId in :groupIds group by m.groupId")
	List<Object[]> countActiveMembersByGroupIds(@Param("groupIds") List<String> groupIds);

	// 방장 먼저, 그다음 가입 순
	@Query("select new com.example.iknewit.group.GroupMemberView(u.id, u.nickname, u.profileImageKey, m.role, m.createdAt) "
		+ "from GroupMember m, User u where u.id = m.userId and u.deletedAt is null and m.groupId = :groupId "
		+ "order by case when m.role = :owner then 0 else 1 end, m.createdAt, m.id")
	List<GroupMemberView> findActiveMemberViews(@Param("groupId") String groupId, @Param("owner") GroupRole owner);

	@Query("select new com.example.iknewit.group.MyGroupView(g, m.role) from GroupMember m, StudyGroup g "
		+ "where g.id = m.groupId and m.userId = :userId order by m.createdAt desc, m.id desc")
	List<MyGroupView> findMyGroups(@Param("userId") String userId);

	// 방장을 넘길 사람: 나를 뺀 멤버 중 가장 먼저 가입한 사람. activeOnly면 탈퇴 유예 중인 사용자는 뺀다
	@Query("select m from GroupMember m, User u where u.id = m.userId and m.groupId = :groupId and m.userId <> :userId "
		+ "and u.deletedAt is null order by m.createdAt, m.id")
	List<GroupMember> findActiveOthersOldestFirst(@Param("groupId") String groupId, @Param("userId") String userId,
		Pageable pageable);

	@Query("select m from GroupMember m where m.groupId = :groupId and m.userId <> :userId order by m.createdAt, m.id")
	List<GroupMember> findOthersOldestFirst(@Param("groupId") String groupId, @Param("userId") String userId,
		Pageable pageable);

	// 방장 넘기기는 내리기 → 올리기 순서로 따로 UPDATE한다. 한 번의 flush에 맡기면 Hibernate가 올리기를 먼저 내보내
	// "그룹당 방장 1명" 부분 유니크 인덱스에 걸릴 수 있다
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update GroupMember m set m.role = :member where m.groupId = :groupId and m.role = :owner")
	int demoteOwner(@Param("groupId") String groupId, @Param("owner") GroupRole owner, @Param("member") GroupRole member);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update GroupMember m set m.role = :owner where m.groupId = :groupId and m.userId = :userId")
	int promote(@Param("groupId") String groupId, @Param("userId") String userId, @Param("owner") GroupRole owner);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from GroupMember m where m.groupId = :groupId and m.userId = :userId")
	int deleteMember(@Param("groupId") String groupId, @Param("userId") String userId);
}
