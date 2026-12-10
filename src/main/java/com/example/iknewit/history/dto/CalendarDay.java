package com.example.iknewit.history.dto;

import java.time.LocalDate;

/** 학습을 완료한 하루. 삭제되지 않은 답변은 사용자당 하루 1건이라 날짜마다 답변이 하나다. */
public record CalendarDay(LocalDate date, String answerId) {
}
