package com.example.iknewit.group.dto;

/** 보낸 항목만 바꾼다. description·notice는 빈 문자열을 보내면 지운다. */
public record GroupUpdateRequest(String name, String description, String visibility, Integer maxMembers,
	String notice, Boolean rankingEnabled) {
}
