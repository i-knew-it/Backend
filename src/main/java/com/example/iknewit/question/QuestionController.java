package com.example.iknewit.question;

import com.example.iknewit.question.dto.QuestionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "질문", description = "오늘의 질문")
@RestController
@RequestMapping("/questions")
public class QuestionController {

	private final QuestionService questionService;

	public QuestionController(QuestionService questionService) {
		this.questionService = questionService;
	}

	@Operation(summary = "오늘의 질문",
		description = "사용자 타임존 기준 오늘의 질문 1개를 돌려줍니다. 같은 날에는 몇 번을 호출해도 같은 질문입니다. "
			+ "선택한 분야·수준에 맞는 질문 중 최근 30일에 나오지 않은 것을 랜덤으로 고르고, 질문이 소진되면 가장 오래전에 나온 질문을 다시 냅니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "403", description = "ONBOARDING_REQUIRED(온보딩 미완료)")
	@ApiResponse(responseCode = "503", description = "NO_QUESTIONS_AVAILABLE(선택한 분야·수준의 질문이 없음)")
	@GetMapping("/today")
	public QuestionResponse today(@AuthenticationPrincipal String userId) {
		return questionService.getTodayQuestion(userId);
	}
}
