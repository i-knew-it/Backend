package com.example.iknewit.answer;

import com.example.iknewit.answer.dto.AnswerEditRequest;
import com.example.iknewit.answer.dto.AnswerRequest;
import com.example.iknewit.answer.dto.AnswerResponse;
import com.example.iknewit.answer.dto.CompleteResponse;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "답변", description = "답변 제출 · AI 피드백 · 학습 완료")
@RestController
@RequestMapping("/answers")
public class AnswerController {

	private final AnswerService answerService;
	private final AnswerFeedbackService feedbackService;
	private final AnswerCompletionService completionService;

	public AnswerController(AnswerService answerService, AnswerFeedbackService feedbackService,
		AnswerCompletionService completionService) {
		this.answerService = answerService;
		this.feedbackService = feedbackService;
		this.completionService = completionService;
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

	@Operation(summary = "답변 수정",
		description = "내 답변을 새 내용으로 고치고 AI 분석을 처음부터 다시 시작합니다. 학습을 완료하기 전까지만 가능하고 "
			+ "(분석 중에도 가능), 수정 횟수 상한은 없으며 피드백 재시도 3회 한도에는 세지 않습니다. "
			+ "기존 피드백 항목과 꼬리 질문 대화는 모두 지워지고(꼬리 질문 한도 5개도 처음부터) 피드백은 PENDING으로 돌아갑니다. "
			+ "응답은 피드백 재시도와 같은 형태이며, 이후 피드백 조회 API로 결과를 확인합니다. "
			+ "검증은 제출과 같습니다(공백 제외 10자 이상, 500자 이하).")
	@ApiResponse(responseCode = "202", description = "수정 완료, AI 분석 다시 시작 (feedbackStatus는 PENDING, items는 빈 배열)")
	@ApiResponse(responseCode = "400", description = "ANSWER_TOO_SHORT(공백 제외 10자 미만) 또는 VALIDATION_ERROR(500자 초과 등)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(내 답변이 아니거나 없는·삭제된 답변)")
	@ApiResponse(responseCode = "409", description = "ANSWER_ALREADY_COMPLETED(학습을 이미 완료한 답변)")
	@PutMapping("/{answerId}")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public FeedbackResponse edit(@AuthenticationPrincipal String userId, @PathVariable String answerId,
		@Valid @RequestBody AnswerEditRequest request) {
		return answerService.edit(userId, answerId, request.content());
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

	@Operation(summary = "학습 완료",
		description = "AI 피드백을 확인한 답변의 학습을 완료하고 연속 학습(스트릭)에 반영합니다. 피드백이 COMPLETED인 답변만 완료할 수 있습니다. "
			+ "이미 완료된 답변을 다시 요청해도 에러 없이 같은 응답을 돌려주고 스트릭은 그대로입니다. "
			+ "스트릭은 완료한 시각이 아니라 답변일(사용자 타임존 기준)로 셉니다. 응답에 최신 스트릭이 함께 담깁니다.")
	@ApiResponse(responseCode = "200", description = "학습 완료 (이미 완료된 답변이면 같은 응답)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(내 답변이 아니거나 없는 답변)")
	@ApiResponse(responseCode = "409", description = "FEEDBACK_NOT_READY(AI 피드백이 아직 COMPLETED가 아님)")
	@PostMapping("/{answerId}/complete")
	public CompleteResponse complete(@AuthenticationPrincipal String userId, @PathVariable String answerId) {
		return completionService.complete(userId, answerId);
	}
}
