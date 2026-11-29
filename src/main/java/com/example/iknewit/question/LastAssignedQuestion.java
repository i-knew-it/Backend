package com.example.iknewit.question;

import java.time.LocalDate;

// 사용자에게 마지막으로 출제된 날짜 (질문 소진 시 가장 오래전에 나온 질문을 고르는 데 사용)
public record LastAssignedQuestion(String questionId, LocalDate lastAssignedDate) {
}
