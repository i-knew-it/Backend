package com.example.iknewit.answer.dto;

import java.util.List;

// 꼬리 질문 대화 기록. messages는 오래된 것부터(대화 순서)
public record ChatHistoryResponse(List<ChatMessageResponse> messages) {
}
