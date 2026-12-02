package com.example.iknewit.ai;

/**
 * 답변 1건의 AI 피드백을 만들어 저장하는 단계. 성공하면 그대로 끝나고, 실패하면 예외를 던진다.
 * 실제 구현(GPT-4o mini 호출, answer_feedback_items 저장, ai_usage_logs 기록)은 다음 단계에서 채운다.
 */
public interface FeedbackGenerator {

	void generate(String answerId);
}
