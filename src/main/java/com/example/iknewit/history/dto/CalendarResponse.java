package com.example.iknewit.history.dto;

import java.util.List;

/**
 * 학습 캘린더 한 달치. month는 "YYYY-MM", days는 학습을 완료한 날(사용자 타임존 기준 답변일)을 오름차순으로 담는다.
 * 날짜를 누르면 그날의 노트(GET /notes/{answerId})로 갈 수 있도록 각 날에 답변 id를 함께 준다.
 */
public record CalendarResponse(String month, List<CalendarDay> days) {
}
