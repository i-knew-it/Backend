package com.example.iknewit.answer.dto;

import com.example.iknewit.answer.ChatMessage;
import com.example.iknewit.answer.ChatRole;
import java.time.Instant;

public record ChatMessageResponse(String id, ChatRole role, String content, Instant createdAt) {

	public static ChatMessageResponse of(ChatMessage message) {
		return new ChatMessageResponse(message.getId(), message.getRole(), message.getContent(), message.getCreatedAt());
	}
}
