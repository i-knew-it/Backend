package com.example.iknewit.group;

import java.time.Instant;

/** 멤버 목록 조회 프로젝션 (JPQL select new는 중첩 record의 클래스 이름 문제 때문에 별도 파일). */
public record GroupMemberView(String userId, String nickname, String profileImageKey, GroupRole role, Instant joinedAt) {
}
