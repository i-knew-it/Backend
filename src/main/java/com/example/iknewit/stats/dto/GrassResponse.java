package com.example.iknewit.stats.dto;

import com.example.iknewit.history.dto.CalendarDay;
import java.time.LocalDate;
import java.util.List;

/** 잔디: from~to(양끝 포함, 최근 1년)에 학습을 완료한 날과 그날의 답변 id(노트 이동용), 날짜 오름차순. */
public record GrassResponse(LocalDate from, LocalDate to, List<CalendarDay> days) {
}
