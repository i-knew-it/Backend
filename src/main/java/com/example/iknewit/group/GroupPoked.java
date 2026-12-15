package com.example.iknewit.group;

/** 콕 찌르기가 커밋된 뒤 대상에게 알림을 보내기 위한 이벤트. 알림 문구에 쓰는 이름은 찌른 시점의 값이다. */
public record GroupPoked(String groupId, String groupName, String senderNickname, String targetUserId) {
}
