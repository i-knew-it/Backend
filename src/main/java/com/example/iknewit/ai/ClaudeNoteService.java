package com.example.iknewit.ai;

import java.util.List;
import java.util.Set;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

/**
 * Claude(Anthropic)로 학습 노트를 만든다. 모델과 단가는 피드백 분석과 같은 설정(ai.feedback)을 쓰고,
 * 최대 토큰만 노트용(ai.note.max-tokens)을 쓴다. 사용량은 NOTE로 기록된다(기록은 호출하는 쪽이 한다).
 */
@Service
public class ClaudeNoteService implements AiNoteService {

	// 응답이 온전히 끝났다고 볼 수 있는 종료 사유. 토큰 한도(max_tokens) 등 그 밖의 값이면 잘린 노트로 본다
	private static final Set<String> NORMAL_FINISH_REASONS = Set.of("end_turn", "stop_sequence");

	private final ChatModel chatModel;
	private final AiProperties properties;
	private final NoteProperties noteProperties;

	public ClaudeNoteService(ChatModel chatModel, AiProperties properties, NoteProperties noteProperties) {
		this.chatModel = chatModel;
		this.properties = properties;
		this.noteProperties = noteProperties;
	}

	@Override
	public NoteResult generate(String systemPrompt, String userPrompt) {
		Prompt prompt = new Prompt(List.of(new SystemMessage(systemPrompt), new UserMessage(userPrompt)),
			ClaudeSupport.options(properties, noteProperties.maxTokens()));

		ChatResponse response;
		try {
			response = chatModel.call(prompt);
		} catch (RuntimeException e) {
			// 호출 자체가 실패했으므로 토큰 정보가 없다
			throw new AiFeedbackException("AI 호출에 실패했습니다.", e, null);
		}
		if (response == null) {
			throw new AiFeedbackException("AI 응답이 비어 있습니다.", null, null);
		}

		// 여기부터는 호출이 성공한 것이라 응답을 못 쓰더라도 토큰은 이미 썼다
		TokenUsage usage = ClaudeSupport.usageOf(response);
		Generation generation = lastGenerationWithText(response);
		if (generation == null) {
			throw new AiFeedbackException("AI 응답이 비어 있습니다.", null, usage);
		}
		// 종료 사유가 명시돼 있는데 정상이 아니면(토큰 한도로 잘림 등) 잘린 노트를 저장하지 않는다. 한 번에 받는 호출이라 응답이
		// 통째로 온 것이고, 종료 사유 정보가 아예 없는 경우(null, 빈 문자열)까지 실패로 보면 정상 응답을 버릴 수 있어서
		// 그때는 받아들인다
		String finishReason = generation.getMetadata() != null ? generation.getMetadata().getFinishReason() : null;
		if (finishReason != null && !finishReason.isBlank() && !NORMAL_FINISH_REASONS.contains(finishReason)) {
			throw new AiFeedbackException("AI 응답이 정상적으로 끝나지 않았습니다. 종료 사유: " + finishReason, null, usage);
		}
		return new NoteResult(generation.getOutput().getText().trim(), usage);
	}

	// 텍스트가 있는 마지막 생성 결과
	private Generation lastGenerationWithText(ChatResponse response) {
		Generation found = null;
		for (Generation generation : response.getResults()) {
			String text = generation.getOutput() != null ? generation.getOutput().getText() : null;
			if (text != null && !text.isBlank()) {
				found = generation;
			}
		}
		return found;
	}
}
