package com.example.iknewit.group.dto;

/** visibility는 PUBLIC·PRIVATE, maxMembers는 2~50(생략하면 30). 검증은 서비스에서 한다. */
public record GroupCreateRequest(String name, String description, String visibility, Integer maxMembers) {
}
