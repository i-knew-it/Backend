package com.example.iknewit.stats;

import com.example.iknewit.stats.dto.GrassResponse;
import com.example.iknewit.stats.dto.UserStatsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "마이페이지 학습 현황", description = "총 학습일·분야별 성취도·약한 분야·잔디")
@RestController
@RequestMapping("/users/me/stats")
public class StatsController {

	private final StatsService statsService;

	public StatsController(StatsService statsService) {
		this.statsService = statsService;
	}

	@Operation(summary = "학습 통계",
		description = "totalLearnedDays(학습을 완료한 날 수), totalAnswers(제출한 답변 수, 삭제 제외), streak(GET /users/me와 같음), "
			+ "fields(분야별 성취도: 학습 완료 수와 피드백 판정 수, accuracy = 맞음/(맞음+빠뜨림+오류), 판단 보류 제외, 판정이 없으면 null), "
			+ "weakFields(학습을 3회 이상 완료한 분야 중 accuracy가 낮은 순 최대 3개)입니다. 분야는 지금 학습 설정의 분야가 먼저(설정 순서), "
			+ "설정에서 뺐지만 학습한 적 있는 분야가 뒤에 나옵니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@GetMapping
	public UserStatsResponse stats(@AuthenticationPrincipal String userId) {
		return statsService.getStats(userId);
	}

	@Operation(summary = "잔디(최근 1년 학습한 날)",
		description = "to(없으면 사용자 타임존 기준 오늘)를 포함한 최근 365일 중 학습을 완료한 날과 그날의 answerId를 날짜 오름차순으로 줍니다. "
			+ "하루 질문이 1개라 날짜는 학습했는지 여부만 뜻합니다. answerId로 그날의 노트(GET /notes/{answerId})를 열 수 있습니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(to가 YYYY-MM-DD가 아니거나 범위 밖)")
	@GetMapping("/grass")
	public GrassResponse grass(@AuthenticationPrincipal String userId,
		@Parameter(description = "마지막 날짜 (YYYY-MM-DD, 생략하면 오늘)", example = "2026-12-13")
		@RequestParam(required = false) String to) {
		return statsService.getGrass(userId, to);
	}
}
