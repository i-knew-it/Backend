package com.example.iknewit.group;

import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 방장 넘기기와 방장이 떠날 때의 처리. 호출한 쪽의 트랜잭션에 참여한다(사용자 행을 이미 잠근 상태에서 부르므로
 * 잠금 순서가 사용자 → 그룹이 된다).
 */
@Component
public class GroupOwnership {

	private final StudyGroupRepository groupRepository;
	private final GroupMemberRepository memberRepository;

	public GroupOwnership(StudyGroupRepository groupRepository, GroupMemberRepository memberRepository) {
		this.groupRepository = groupRepository;
		this.memberRepository = memberRepository;
	}

	/** 방장을 바꾼다. 내리기 → 올리기 순서로 따로 UPDATE한다(그룹당 방장 1명 인덱스). 그룹 행은 호출한 쪽이 잠근다. */
	void transfer(String groupId, String newOwnerUserId) {
		memberRepository.demoteOwner(groupId, GroupRole.OWNER, GroupRole.MEMBER);
		memberRepository.promote(groupId, newOwnerUserId, GroupRole.OWNER);
	}

	/**
	 * 방장이 그룹을 떠날 때: 탈퇴 유예 중이 아닌 멤버 중 가장 먼저 가입한 사람에게 넘기고, 그런 멤버가 없으면 그룹을 지운다.
	 * 지웠으면 true. 그룹 행은 호출한 쪽이 잠근다.
	 */
	boolean handOverOrDelete(String groupId, String leavingUserId) {
		List<GroupMember> next = memberRepository.findActiveOthersOldestFirst(groupId, leavingUserId, PageRequest.of(0, 1));
		if (next.isEmpty()) {
			groupRepository.deleteGroup(groupId);
			return true;
		}
		transfer(groupId, next.get(0).getUserId());
		return false;
	}

	/**
	 * 회원 탈퇴(30일 유예 시작) 때: 내가 방장인 그룹은 활동 중인 다른 멤버에게 바로 넘긴다(유예 동안 그룹 관리가 멈추지 않게).
	 * 넘길 사람이 없으면 그대로 둔다(복구하면 계속 방장이고, 완전 삭제 때 다시 처리한다). 멤버 자격은 남는다.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void onAccountWithdrawn(String userId) {
		forEachOwnedGroupLocked(userId, groupId -> {
			List<GroupMember> next = memberRepository.findActiveOthersOldestFirst(groupId, userId, PageRequest.of(0, 1));
			if (!next.isEmpty()) {
				transfer(groupId, next.get(0).getUserId());
			}
		});
	}

	/**
	 * 회원 완전 삭제 때: 내가 방장인 그룹은 남은 멤버(활동 중인 멤버 먼저, 없으면 탈퇴 유예 중인 멤버)에게 넘기고,
	 * 남은 멤버가 없으면 그룹을 지운다. 내 멤버 행은 완전 삭제가 group_members에서 함께 지운다.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void onAccountPurged(String userId) {
		forEachOwnedGroupLocked(userId, groupId -> {
			List<GroupMember> next = memberRepository.findActiveOthersOldestFirst(groupId, userId, PageRequest.of(0, 1));
			if (next.isEmpty()) {
				next = memberRepository.findOthersOldestFirst(groupId, userId, PageRequest.of(0, 1));
			}
			if (next.isEmpty()) {
				groupRepository.deleteGroup(groupId);
			} else {
				transfer(groupId, next.get(0).getUserId());
			}
		});
	}

	/**
	 * 내가 속한 <b>모든</b> 그룹을 그룹 id 순으로 잠그고, 잠근 뒤에 다시 읽은 내 역할이 OWNER일 때만 action을 실행한다(PR #89 리뷰).
	 * - 방장인 그룹만 미리 골라 두면, 내가 탈퇴를 커밋하기 전에 다른 요청(방장의 나가기·방장 넘기기)이 아직 활동 중으로 보이는
	 *   나를 방장으로 올렸을 때 놓쳐서, 탈퇴한 사용자가 방장으로 남는다. 모든 그룹을 잠근 뒤 확인하면 그 변경이 커밋된 뒤에 보게 된다
	 * - 반대로 잠금을 기다리는 사이 내가 방장을 넘겼다면 이미 끝난 지정을 다시 바꾸지 않는다
	 * 호출한 쪽이 사용자 행을 먼저 잠그므로 잠금 순서는 사용자 → 그룹이다.
	 */
	private void forEachOwnedGroupLocked(String userId, java.util.function.Consumer<String> action) {
		for (String groupId : memberRepository.findGroupIdsByUserId(userId)) {
			if (groupRepository.findByIdForUpdate(groupId).isEmpty()) {
				continue;
			}
			if (memberRepository.findRole(groupId, userId).orElse(null) == GroupRole.OWNER) {
				action.accept(groupId);
			}
		}
	}
}
