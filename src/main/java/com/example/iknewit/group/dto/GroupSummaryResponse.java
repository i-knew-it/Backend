package com.example.iknewit.group.dto;

/** 공개 그룹 목록 항목. joined는 내가 이미 멤버인지. */
public record GroupSummaryResponse(String groupId, String name, String description, String visibility,
	long memberCount, int maxMembers, boolean joined) {
}
