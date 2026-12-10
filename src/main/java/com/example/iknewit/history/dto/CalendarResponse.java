package com.example.iknewit.history.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 학습 캘린더 한 달치. month는 "YYYY-MM", completedDates는 학습을 완료한 날짜(사용자 타임존 기준 답변일)를 오름차순으로 담는다.
 */
public record CalendarResponse(String month, List<LocalDate> completedDates) {
}
