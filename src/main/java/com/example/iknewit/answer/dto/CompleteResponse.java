package com.example.iknewit.answer.dto;

import com.example.iknewit.answer.AnswerStatus;
import com.example.iknewit.user.dto.StreakResponse;

/**
 * 학습 완료 응답. 완료 직후 화면이 스트릭을 따로 조회하지 않고 바로 갱신할 수 있도록 스트릭을 함께 돌려준다.
 */
public record CompleteResponse(String answerId, AnswerStatus status, StreakResponse streak) {
}
