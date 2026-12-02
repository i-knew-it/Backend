package com.example.iknewit.answer.dto;

import com.example.iknewit.answer.FeedbackStatus;
import com.example.iknewit.answer.Judgment;
import java.util.List;

/**
 * 피드백 조회·재시도 응답. items는 COMPLETED일 때만 채워지고, remainingRetries는 앞으로 더 시도할 수 있는 횟수다.
 */
public record FeedbackResponse(
	String answerId,
	FeedbackStatus feedbackStatus,
	int remainingRetries,
	List<Item> items
) {

	// targetText: CORRECT·WRONG은 사용자 답변 중 해당 부분, MISSING·UNCERTAIN은 null
	public record Item(Judgment judgment, String targetText, String reason) {
	}
}
