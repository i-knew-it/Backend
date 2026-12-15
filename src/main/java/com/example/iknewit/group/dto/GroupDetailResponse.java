package com.example.iknewit.group.dto;

import java.util.List;

/**
 * 그룹 상세. 멤버가 아니면(공개 그룹만 볼 수 있음) joined=false, myRole·inviteCode·members는 null이다.
 * 초대 코드는 멤버 모두에게 보여 준다(멤버가 친구를 초대할 수 있게).
 */
public record GroupDetailResponse(String groupId, String name, String description, String visibility, String notice,
	long memberCount, int maxMembers, boolean rankingEnabled, boolean joined, String myRole, String inviteCode,
	List<GroupMemberResponse> members) {
}
