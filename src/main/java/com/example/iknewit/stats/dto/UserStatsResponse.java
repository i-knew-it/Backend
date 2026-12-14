package com.example.iknewit.stats.dto;

import com.example.iknewit.user.dto.StreakResponse;
import java.util.List;

/**
 * 마이페이지 학습 현황. weakFields는 학습을 3회 이상 완료한 분야 중 accuracy가 낮은 순 최대 3개다(분야 태그).
 */
public record UserStatsResponse(
	long totalLearnedDays,
	long totalAnswers,
	StreakResponse streak,
	List<FieldStat> fields,
	List<String> weakFields
) {
}
