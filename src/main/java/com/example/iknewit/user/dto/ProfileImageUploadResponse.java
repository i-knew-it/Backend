package com.example.iknewit.user.dto;

/**
 * 업로드 주소. 프론트는 uploadUrl로 PUT 요청을 보내되 Content-Type 헤더를 contentType과 똑같이, 본문을 요청한 크기의
 * 파일 그대로 보낸다(다르면 저장소가 서명 불일치로 거절). 올린 뒤 key로 PUT /users/me/profile-image를 호출한다.
 */
public record ProfileImageUploadResponse(String uploadUrl, String key, String contentType, long expiresInSeconds) {
}
