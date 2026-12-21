package com.example.iknewit.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 학습 노트 생성 설정. 모델과 단가는 피드백 분석과 같은 {@link AiProperties}(ai.feedback)를 쓰고,
 * 노트는 판정 JSON보다 훨씬 긴 마크다운이라 최대 토큰만 따로 둔다.
 */
@ConfigurationProperties(prefix = "ai.note")
public record NoteProperties(@DefaultValue("4096") int maxTokens) {

	public NoteProperties {
		if (maxTokens <= 0) {
			throw new IllegalArgumentException("ai.note.max-tokens는 양수여야 합니다.");
		}
	}
}
