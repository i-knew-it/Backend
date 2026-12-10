package com.example.iknewit.user.dto;

import java.util.List;

/** 내 학습 설정: 고른 분야와 분야별 수준(고른 순서대로). 알림 설정은 /notifications/settings에 따로 있다. */
public record UserSettingsResponse(List<FieldLevelResponse> fields) {
}
