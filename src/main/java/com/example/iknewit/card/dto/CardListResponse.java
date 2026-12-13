package com.example.iknewit.card.dto;

import java.util.List;

/** nextCursor는 마지막 항목의 cardId이고, 마지막 페이지면 null이다. */
public record CardListResponse(List<CardResponse> items, String nextCursor) {
}
