package com.example.iknewit.group.dto;

/** 내 그룹 목록 항목. role은 내 역할(OWNER·MEMBER). */
public record MyGroupResponse(String groupId, String name, String visibility, String notice, long memberCount,
	int maxMembers, String role) {
}
