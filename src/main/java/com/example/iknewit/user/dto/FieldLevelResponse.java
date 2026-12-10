package com.example.iknewit.user.dto;

import com.example.iknewit.common.LevelType;
import com.example.iknewit.user.UserLevel;

public record FieldLevelResponse(String conceptTag, LevelType level) {

	public static FieldLevelResponse from(UserLevel level) {
		return new FieldLevelResponse(level.getConceptTag(), level.getLevel());
	}
}
