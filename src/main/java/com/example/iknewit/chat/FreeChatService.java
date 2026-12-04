package com.example.iknewit.chat;

import com.example.iknewit.ai.AiCostCalculator;
import com.example.iknewit.ai.AiFeature;
import com.example.iknewit.ai.AiUsageLog;
import com.example.iknewit.ai.AiUsageLogRepository;
import com.example.iknewit.ai.ChatPromptBuilder;
import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.ChatStreamAbortedException;
import com.example.iknewit.ai.ChatTurn;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.ChatContent;
import com.example.iknewit.answer.ChatRole;
import com.example.iknewit.answer.StreamableChat;
import com.example.iknewit.answer.dto.ChatHistoryResponse;
import com.example.iknewit.answer.dto.ChatMessageResponse;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.UserRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자유 채팅(답변 맥락이 없는 범용 AI 채팅)의 DB 쪽 일: 이력 조회, 요청 검증과 AI에 보낼 대화 구성, 응답 저장.
 * 사용자당 대화가 하나로 이어지고 저장은 전부 하지만, AI에는 최근 메시지 일부만 보내 비용이 계속 커지지 않게 한다.
 * AI 호출은 여기서 하지 않는다(DB 트랜잭션·커넥션을 붙잡지 않도록 {@link com.example.iknewit.answer.ChatStreamer}가
 * 트랜잭션 밖에서 호출한다). 대화는 항상 사용자가 먼저 시작한다(AI가 먼저 말하지 않는다).
 * 일일 사용 한도는 {@link FreeChatUsageLimiter}가 AI를 부르기 전에 센다(이 서비스는 대화 저장만 맡는다).
 */
@Service
public class FreeChatService {

	static final int MAX_CONTENT_LENGTH = 500;
	// 기록 조회로 돌려주는 최근 메시지 수
	static final int HISTORY_LIMIT = 50;
	// AI에 보내는 최근 메시지 수(사용자·AI 메시지를 합쳐서). 이력 전체를 매번 보내면 대화가 길어질수록 입력 토큰이 계속 는다
	static final int AI_CONTEXT_MESSAGES = 20;

	/**
	 * AI 호출 전에 검증을 마치고 만든 한 번의 대화 차례. userContent는 이번에 보낸 사용자 메시지(앞뒤 공백을 뺀 값)다.
	 * expectedLastMessageId는 준비할 때 본 마지막 메시지 id(대화가 비어 있었다면 null)로, 저장할 때 그사이 다른 요청이
	 * 대화를 바꾸지 않았는지 확인하는 기준이다.
	 */
	public record PreparedFreeTurn(String userContent, String expectedLastMessageId, String systemPrompt,
		List<ChatTurn> turns) {
	}

	private final UserRepository userRepository;
	private final FreeChatMessageRepository messageRepository;
	private final AiUsageLogRepository usageLogRepository;
	private final AiCostCalculator costCalculator;
	private final ChatPromptBuilder promptBuilder;

	public FreeChatService(UserRepository userRepository, FreeChatMessageRepository messageRepository,
		AiUsageLogRepository usageLogRepository, AiCostCalculator costCalculator, ChatPromptBuilder promptBuilder) {
		this.userRepository = userRepository;
		this.messageRepository = messageRepository;
		this.usageLogRepository = usageLogRepository;
		this.costCalculator = costCalculator;
		this.promptBuilder = promptBuilder;
	}

	/** 최근 {@value #HISTORY_LIMIT}개 메시지를 오래된 것부터 돌려준다(채팅창을 다시 열 때 대화를 복구하는 용도). */
	@Transactional(readOnly = true)
	public ChatHistoryResponse getHistory(String userId) {
		requireActiveUser(userId);
		List<FreeChatMessage> latest = new ArrayList<>(messageRepository.findTop50ByUserIdOrderByIdDesc(userId));
		Collections.reverse(latest);
		return new ChatHistoryResponse(latest.stream().map(FreeChatService::toResponse).toList());
	}

	/**
	 * 검증 순서: 길이(400) → 사용할 수 없는 문자(400) → 빈 메시지(400). 모든 호출에 content가 필요하다(1~500자).
	 * 양끝의 유니코드 공백까지 지우고, 지운 뒤 비어 있으면 AI 호출과 일일 횟수 차감 전에 거절한다. NUL(U+0000)이 있으면
	 * 저장할 수 없어서(PostgreSQL text) 스트리밍을 시작하기 전에 거절한다.
	 * AI에는 최근 {@value #AI_CONTEXT_MESSAGES}개 메시지와 이번 메시지만 보낸다. 대화는 USER 턴으로 시작해야 해서,
	 * 잘라낸 첫 턴이 AI 응답이면 그 턴은 뺀다.
	 */
	@Transactional(readOnly = true)
	public PreparedFreeTurn prepare(String userId, String rawContent) {
		String content = ChatContent.normalize(rawContent);
		if (content.length() > MAX_CONTENT_LENGTH) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "메시지는 " + MAX_CONTENT_LENGTH + "자 이하로 입력해주세요.");
		}
		if (ChatContent.containsNul(content)) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, ChatContent.INVALID_CHARACTER_MESSAGE);
		}
		requireActiveUser(userId);
		if (content.isEmpty()) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "메시지를 입력해주세요.");
		}

		List<FreeChatMessage> recent = new ArrayList<>(messageRepository.findTop20ByUserIdOrderByIdDesc(userId));
		Collections.reverse(recent);
		// 마지막 메시지 id는 AI에 보내는 범위(최근 20개)가 아니라 저장된 대화의 마지막이다. 가장 최근 것이 recent의 마지막이다
		String lastMessageId = recent.isEmpty() ? null : recent.get(recent.size() - 1).getId();
		List<ChatTurn> turns = new ArrayList<>();
		for (FreeChatMessage message : recent) {
			turns.add(message.getRole() == ChatRole.USER ? ChatTurn.user(message.getContent())
				: ChatTurn.assistant(message.getContent()));
		}
		turns.add(ChatTurn.user(content));
		return new PreparedFreeTurn(content, lastMessageId, promptBuilder.freeChatSystemPrompt(),
			ChatTurn.startingWithUser(turns));
	}

	/**
	 * 준비한 대화를 {@link com.example.iknewit.answer.ChatStreamer}가 스트리밍할 수 있는 형태로 바꾼다
	 * (저장과 사용량 기록은 이 서비스가 한다). service는 스프링이 만든 프록시여야 한다. 이 클래스 안의 this로 commit을
	 * 부르면 프록시를 거치지 않아 {@code @Transactional}이 적용되지 않으므로, 프록시를 가진 호출자(컨트롤러)가 자기
	 * 서비스를 넘겨서 정적으로 만든다.
	 */
	public static StreamableChat streamable(FreeChatService service, String userId, PreparedFreeTurn turn) {
		return new StreamableChat() {
			@Override
			public String logKey() {
				return "free";
			}

			@Override
			public String systemPrompt() {
				return turn.systemPrompt();
			}

			@Override
			public List<ChatTurn> turns() {
				return turn.turns();
			}

			@Override
			public ChatMessageResponse commit(String ignoredUserId, ChatReply reply, BooleanSupplier claimWrite) {
				return service.commit(userId, turn, reply, claimWrite);
			}

			@Override
			public void recordUsage(TokenUsage usage) {
				service.recordUsage(usage);
			}
		};
	}

	/**
	 * AI 응답이 모두 도착한 뒤에 사용자 메시지와 AI 메시지를 한 트랜잭션으로 저장하고 사용량을 기록한다.
	 * 호출이 실패하면 아무것도 저장하지 않으므로 사용자는 같은 메시지를 그대로 다시 보낼 수 있다.
	 * 사용자 행을 잠근 뒤 "준비할 때 본 마지막 메시지가 아직 마지막인지" 확인해서, 같은 사용자에게 동시에 온 요청이
	 * 서로의 대화를 덮어쓰지 못하게 한다(나중에 저장하려는 쪽은 409 CHAT_CONFLICT).
	 * claimWrite는 잠금을 얻고 검증을 마친 뒤 첫 저장 직전에 한 번 호출된다. false를 돌려주면(받는 쪽이 이미 종료됨)
	 * 아무것도 저장하지 않고 {@link ChatStreamAbortedException}을 던진다.
	 */
	@Transactional
	public ChatMessageResponse commit(String userId, PreparedFreeTurn turn, ChatReply reply, BooleanSupplier claimWrite) {
		// Access Token은 DB를 확인하지 않으므로 그 사이 탈퇴한 계정이면 인증이 유효하지 않은 것으로 본다
		userRepository.findByIdForUpdate(userId).orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		String lastMessageId = messageRepository.findFirstByUserIdOrderByIdDesc(userId)
			.map(FreeChatMessage::getId).orElse(null);
		if (!Objects.equals(lastMessageId, turn.expectedLastMessageId())) {
			throw new ApiException(ErrorCode.CHAT_CONFLICT);
		}

		if (!claimWrite.getAsBoolean()) {
			throw new ChatStreamAbortedException("저장하기 전에 연결이 종료되었습니다.", null);
		}

		// 사용자 메시지를 먼저 저장해서 ULID(저장 순서)가 사용자 → AI 순서가 되게 한다
		messageRepository.saveAndFlush(FreeChatMessage.builder()
			.userId(userId).role(ChatRole.USER).content(turn.userContent()).build());
		FreeChatMessage assistant = messageRepository.saveAndFlush(FreeChatMessage.builder()
			.userId(userId).role(ChatRole.ASSISTANT).content(reply.text().trim()).build());
		saveUsage(reply.usage());
		return toResponse(assistant);
	}

	// AI 응답을 못 썼지만(빈 응답 등) 토큰은 이미 쓴 경우의 사용량 기록. 토큰 정보가 없으면 남기지 않는다
	@Transactional
	public void recordUsage(TokenUsage usage) {
		saveUsage(usage);
	}

	// 자유 채팅은 답변이 없어서 answer_id 없이 CHAT으로 기록한다(ai_usage_logs.answer_id는 null을 허용한다)
	private void saveUsage(TokenUsage usage) {
		if (usage == null) {
			return;
		}
		usageLogRepository.save(AiUsageLog.builder()
			.answerId(null)
			.feature(AiFeature.CHAT)
			.promptTokens(usage.promptTokens())
			.completionTokens(usage.completionTokens())
			.estimatedCostUsd(costCalculator.estimate(usage))
			.build());
	}

	private static ChatMessageResponse toResponse(FreeChatMessage message) {
		return new ChatMessageResponse(message.getId(), message.getRole(), message.getContent(), message.getCreatedAt());
	}

	// Access Token은 DB를 확인하지 않으므로, 토큰이 유효해도 그 사이 탈퇴(soft delete)한 계정일 수 있다.
	// 이 경우 인증이 유효하지 않은 것으로 본다(다른 API와 같은 처리)
	private void requireActiveUser(String userId) {
		if (!userRepository.existsByIdAndDeletedAtIsNull(userId)) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
	}
}
