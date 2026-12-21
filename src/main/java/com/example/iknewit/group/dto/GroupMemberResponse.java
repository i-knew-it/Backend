package com.example.iknewit.group.dto;

import java.time.Instant;

/** role은 OWNER·MEMBER, profileImageUrl은 이미지가 없으면 null. */
public record GroupMemberResponse(String userId, String nickname, String profileImageUrl, String role,
	Instant joinedAt) {
}
