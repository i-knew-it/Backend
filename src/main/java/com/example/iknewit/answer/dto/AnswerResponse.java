package com.example.iknewit.answer.dto;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.FeedbackStatus;

public record AnswerResponse(String answerId, FeedbackStatus feedbackStatus) {

	public static AnswerResponse of(Answer answer) {
		return new AnswerResponse(answer.getId(), answer.getFeedbackStatus());
	}
}
