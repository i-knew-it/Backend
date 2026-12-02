package com.example.iknewit.answer;

import com.example.iknewit.answer.dto.AnswerRequest;
import com.example.iknewit.answer.dto.AnswerResponse;
import com.example.iknewit.answer.dto.FeedbackResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
	private final AnswerFeedbackService feedbackService;

	public AnswerController(AnswerService answerService, AnswerFeedbackService feedbackService) {
		this.answerService = answerService;
		this.feedbackService = feedbackService;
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

	@Operation(summary = "AI 피드백 조회",
		description = "답변의 AI 피드백 상태와 판정 항목을 돌려줍니다. 분석이 끝날 때까지(PENDING) 주기적으로 호출하면 됩니다. "
			+ "items는 feedbackStatus가 COMPLETED일 때만 채워지고, remainingRetries는 앞으로 더 재시도할 수 있는 횟수입니다. "
			+ "COMPLETED를 처음 조회하면 피드백 확인 시각이 기록됩니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공 (PENDING / COMPLETED / FAILED)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(내 답변이 아니거나 없는 답변)")
	@GetMapping("/{answerId}/feedback")
	public FeedbackResponse feedback(@AuthenticationPrincipal String userId, @PathVariable String answerId) {
		return feedbackService.getFeedback(userId, answerId);
	}

	@Operation(summary = "AI 피드백 재시도",
		description = "분석이 실패(FAILED)한 답변의 AI 피드백을 다시 시작합니다. 답변당 최대 3회까지이고, "
			+ "응답 시점의 feedbackStatus는 PENDING입니다. 이후 피드백 조회 API로 결과를 확인합니다.")
	@ApiResponse(responseCode = "202", description = "재시도 시작")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(내 답변이 아니거나 없는 답변)")
	@ApiResponse(responseCode = "409", description = "FEEDBACK_NOT_RETRYABLE(FAILED가 아님) 또는 FEEDBACK_RETRY_LIMIT_EXCEEDED(3회 소진)")
	@PostMapping("/{answerId}/feedback/retry")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public FeedbackResponse retryFeedback(@AuthenticationPrincipal String userId, @PathVariable String answerId) {
		return feedbackService.retry(userId, answerId);
	}
}
