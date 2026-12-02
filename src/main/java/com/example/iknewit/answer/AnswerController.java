package com.example.iknewit.answer;

import com.example.iknewit.answer.dto.AnswerRequest;
import com.example.iknewit.answer.dto.AnswerResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "답변", description = "답변 제출 · AI 피드백")
@RestController
@RequestMapping("/answers")
public class AnswerController {

	private final AnswerService answerService;

	public AnswerController(AnswerService answerService) {
		this.answerService = answerService;
	}

	@Operation(summary = "답변 제출",
		description = "오늘의 질문에 대한 답변을 저장하고 AI 분석을 시작합니다. 답변은 AI 분석보다 먼저 저장되며, "
			+ "분석이 실패해도 답변은 남습니다. 응답 시점의 feedbackStatus는 항상 PENDING입니다.")
	@ApiResponse(responseCode = "202", description = "답변 저장 완료, AI 분석 시작")
	@ApiResponse(responseCode = "400", description = "ANSWER_TOO_SHORT(공백 제외 10자 미만) 또는 VALIDATION_ERROR")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(오늘 배정된 질문이 아님)")
	@ApiResponse(responseCode = "409", description = "ALREADY_ANSWERED_TODAY(오늘 이미 제출)")
	@PostMapping
	@ResponseStatus(HttpStatus.ACCEPTED)
	public AnswerResponse submit(@AuthenticationPrincipal String userId, @Valid @RequestBody AnswerRequest request) {
		return answerService.submit(userId, request);
	}
}
