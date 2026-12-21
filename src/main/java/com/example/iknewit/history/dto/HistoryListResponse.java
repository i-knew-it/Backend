package com.example.iknewit.history.dto;

import java.util.List;

/**
 * 학습 기록 목록 한 페이지. nextCursor를 다음 요청의 cursor로 그대로 보내면 이어지는 페이지를 받는다(마지막 페이지면 null).
 */
public record HistoryListResponse(List<HistoryItem> items, String nextCursor) {
}
