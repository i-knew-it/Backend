package com.example.iknewit.answer.dto;

import com.example.iknewit.answer.FeedbackFailureReason;
import com.example.iknewit.answer.FeedbackStatus;
import com.example.iknewit.answer.Judgment;
import java.util.List;

/**
 * 피드백 조회·재시도 응답. items는 COMPLETED일 때만 채워지고, remainingRetries는 앞으로 더 시도할 수 있는 횟수다.
 * content는 사용자가 제출한 답변 원문이다(저장된 값, 앞뒤 공백은 제출 때 잘렸다). 피드백 항목의 targetText가
 * 답변의 어느 부분인지 화면에 표시하려면 원문이 필요하고, 새로고침해도 다시 받을 수 있어야 해서 함께 내려준다.
 * learningCompleted는 이 답변의 학습을 이미 완료했는지다(AI 피드백 상태 feedbackStatus와는 별개).
 * 피드백 화면을 새로고침해도 완료 버튼을 보여 줄지 판단하는 용도다.
 * errorCode·errorMessage는 feedbackStatus가 FAILED일 때만 값이 있고(그 외는 null) 실패 원인과 사용자에게 보여 줄 문구다.
 * errorCode는 AI_UNAVAILABLE / AI_RESPONSE_INVALID / ANALYSIS_INTERRUPTED / INTERNAL_ERROR 중 하나이고, 원인이 기록되지 않은
 * 예전 실패는 errorCode가 null이어도 errorMessage에는 일반 문구가 담긴다.
 */
public record FeedbackResponse(
	String answerId,
	FeedbackStatus feedbackStatus,
	String content,
	int remainingRetries,
	boolean learningCompleted,
	FeedbackFailureReason errorCode,
	String errorMessage,
	List<Item> items
) {

	// id는 항목 식별자(ULID, 저장 순서대로 커진다). targetText: CORRECT·WRONG은 사용자 답변 중 해당 부분, MISSING·UNCERTAIN은 null
	public record Item(String id, Judgment judgment, String targetText, String reason) {
	}
}
