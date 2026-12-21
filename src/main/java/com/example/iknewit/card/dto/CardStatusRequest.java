package com.example.iknewit.card.dto;

/** status: REVIEW_AGAIN(다시 보기) / UNDERSTOOD(이해했어요) / DEFAULT(표시 해제). 문자열로 받아 서비스에서 검증한다. */
public record CardStatusRequest(String status) {
}
