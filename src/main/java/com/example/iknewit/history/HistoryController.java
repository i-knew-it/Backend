package com.example.iknewit.history;

import com.example.iknewit.history.dto.CalendarResponse;
import com.example.iknewit.history.dto.HistoryListResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "학습 기록", description = "월별 학습 완료 캘린더와 제출한 답변 목록")
@RestController
@RequestMapping("/history")
public class HistoryController {

	private final HistoryService historyService;

	public HistoryController(HistoryService historyService) {
		this.historyService = historyService;
	}

	@Operation(summary = "학습 캘린더",
		description = "해당 월에 학습을 완료한 날 목록(오름차순)입니다. 각 날은 {date, answerId}이고, answerId로 그날의 노트"
			+ "(GET /notes/{answerId})를 조회합니다. 날짜는 답변일(사용자 타임존 기준)이고, "
			+ "완료하지 않은 답변과 삭제된 답변은 빠집니다. month를 생략하면 사용자 타임존 기준 이번 달입니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(month 형식이 YYYY-MM이 아님)")
	@GetMapping("/calendar")
	public CalendarResponse calendar(@AuthenticationPrincipal String userId,
		@Parameter(description = "조회할 달 (YYYY-MM)", example = "2026-12")
		@RequestParam(required = false) String month) {
		return historyService.getCalendar(userId, month);
	}

	@Operation(summary = "학습 기록 목록",
		description = "제출한 답변을 최신순(답변일 내림차순)으로 내려줍니다. 학습 완료 여부와 상관없이 모두 포함하고 "
			+ "learningCompleted로 구분합니다(삭제된 답변 제외). conceptTag로 분야를 거를 수 있고, "
			+ "다음 페이지는 응답의 nextCursor를 cursor로 보내 받습니다(마지막 페이지면 nextCursor가 null).")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "400",
		description = "VALIDATION_ERROR(지원하지 않는 분야, limit이 1~50 밖, 잘못된 cursor)")
	@GetMapping
	public HistoryListResponse list(@AuthenticationPrincipal String userId,
		@Parameter(description = "분야 필터 (온보딩의 13개 분야 중 하나)", example = "OS")
		@RequestParam(required = false) String conceptTag,
		@Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략)")
		@RequestParam(required = false) String cursor,
		@Parameter(description = "페이지 크기 (1~50, 기본 20)", example = "20")
		@RequestParam(required = false) String limit) {
		return historyService.getHistory(userId, conceptTag, cursor, limit);
	}
}
