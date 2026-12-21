package com.example.iknewit.ai;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

/**
 * Claude(Anthropic)로 꼬리 질문 대화를 이어 가며 응답을 스트리밍한다. 모델과 최대 토큰은 피드백 분석과 같은
 * 설정(ai.feedback)을 쓴다. 피드백 분석({@link ClaudeService})과 클래스를 나눠서, 제공자를 각각 따로 바꿀 수 있고
 * 한쪽을 가짜로 바꿔 테스트할 때 다른 쪽이 영향을 받지 않는다.
 * 호출 실패와 빈 응답은 {@link AiFeedbackException}으로 통일하고, 토큰을 이미 썼다면 사용량을 함께 담는다.
 */
@Service
public class ClaudeChatService implements AiChatService {

	// 스트리밍 조각 사이에 이 시간 동안 아무것도 오지 않으면 멈춘 것으로 보고 호출을 끊는다
	private static final Duration STREAM_IDLE_TIMEOUT = Duration.ofSeconds(30);

	// 응답이 온전히 끝났다고 볼 수 있는 종료 사유. 그 밖의 값(max_tokens, refusal 등)이나 없음(종료 신호 없이 끝남)은 실패로 본다
	private static final Set<String> NORMAL_FINISH_REASONS = Set.of("end_turn", "stop_sequence");

	private final ChatModel chatModel;
	private final AiProperties properties;

	public ClaudeChatService(ChatModel chatModel, AiProperties properties) {
		this.chatModel = chatModel;
		this.properties = properties;
	}

	@Override
	public ChatReply stream(String systemPrompt, List<ChatTurn> turns, Consumer<String> onText) {
		List<Message> messages = new ArrayList<>();
		messages.add(new SystemMessage(systemPrompt));
		for (ChatTurn turn : turns) {
			messages.add(turn.role() == ChatTurn.Role.USER
				? new UserMessage(turn.content()) : new AssistantMessage(turn.content()));
		}
		Prompt prompt = new Prompt(messages, ClaudeSupport.options(properties));

		StringBuilder text = new StringBuilder();
		TokenUsage usage = null;
		// 마지막 조각에만 오는 종료 사유(실제 호출로 확인: 정상 end_turn, 토큰 한도 max_tokens, 나머지 조각은 null)
		String finishReason = null;
		// Stream을 닫으면 아직 오고 있는 AI 응답 수신이 취소된다. onText가 예외를 던지는 경우(클라이언트가 끊김)에
		// 끝까지 받아서 토큰을 더 쓰는 일이 없도록 try-with-resources로 감싼다
		try (Stream<ChatResponse> chunks = chatModel.stream(prompt).timeout(STREAM_IDLE_TIMEOUT).toStream()) {
			for (Iterator<ChatResponse> it = chunks.iterator(); it.hasNext();) {
				ChatResponse chunk = it.next();
				// 사용량을 텍스트 전달보다 먼저 읽는다. 같은 조각에 둘이 함께 오는데 전달 중에 받는 쪽이 끊기면
				// (onText가 예외를 던지면) 그 조각의 사용량을 놓치기 때문이다
				TokenUsage chunkUsage = ClaudeSupport.usageOf(chunk);
				if (chunkUsage != null) {
					usage = chunkUsage;
				}
				String chunkFinishReason = finishReasonOf(chunk);
				if (chunkFinishReason != null) {
					finishReason = chunkFinishReason;
				}
				String piece = textOf(chunk);
				if (piece != null && !piece.isEmpty()) {
					text.append(piece);
					onText.accept(piece);
				}
			}
		} catch (ChatStreamAbortedException e) {
			// onText가 던진 예외(클라이언트 연결 끊김 등)는 AI 호출 실패와 구분해서 전달하되, 그때까지 받은 사용량을 담는다
			throw new ChatStreamAbortedException(e.getMessage(), e.getCause(), usage);
		} catch (RuntimeException e) {
			// 호출이 중간에 실패했다. 사용량은 마지막 조각에 오는 경우가 많아 아직 못 받았을 수 있다(그러면 null).
			// 이미 받았다면 토큰은 쓴 것이므로 함께 담아서 비용이 기록되게 한다
			throw new AiFeedbackException("AI 호출에 실패했습니다.", e, usage);
		}
		if (text.toString().isBlank()) {
			// 호출은 성공했는데 쓸 수 있는 응답이 없다: 토큰은 이미 썼다
			throw new AiFeedbackException("AI 응답이 비어 있습니다.", null, usage);
		}
		// Set.of(...).contains(null)은 NPE라서 null을 먼저 거른다
		if (finishReason == null || !NORMAL_FINISH_REASONS.contains(finishReason)) {
			// 종료 신호 없이 스트림이 끝났거나(중간에 끊김) 토큰 한도 등으로 잘렸다: 잘린 응답을 대화에 저장하지 않는다.
			// 토큰은 이미 썼으므로 사용량은 함께 담는다
			throw new AiFeedbackException("AI 응답이 정상적으로 끝나지 않았습니다. 종료 사유: " + finishReason, null, usage);
		}
		return new ChatReply(text.toString(), usage);
	}

	// 스트리밍 조각의 종료 사유(Anthropic stop_reason). 종료 조각이 아니면 null
	private String finishReasonOf(ChatResponse chunk) {
		Generation generation = chunk == null ? null : chunk.getResult();
		return generation != null && generation.getMetadata() != null ? generation.getMetadata().getFinishReason() : null;
	}

	// 스트리밍 조각 하나의 텍스트. 텍스트가 없는 조각(시작·종료 신호 등)은 null
	private String textOf(ChatResponse chunk) {
		Generation generation = chunk == null ? null : chunk.getResult();
		return generation != null && generation.getOutput() != null ? generation.getOutput().getText() : null;
	}
}
