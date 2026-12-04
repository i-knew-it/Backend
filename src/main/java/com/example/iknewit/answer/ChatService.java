package com.example.iknewit.answer;

import com.example.iknewit.ai.AiCostCalculator;
import com.example.iknewit.ai.AiFeature;
import com.example.iknewit.ai.AiUsageLog;
import com.example.iknewit.ai.AiUsageLogRepository;
import com.example.iknewit.ai.ChatPromptBuilder;
import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.ChatStreamAbortedException;
import com.example.iknewit.ai.ChatTurn;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.dto.ChatHistoryResponse;
import com.example.iknewit.answer.dto.ChatMessageResponse;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.user.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 답변 채팅(답변 맥락을 아는 대화)의 DB 쪽 일: 이력 조회, 요청 검증과 AI에 보낼 대화 구성, 응답 저장.
 * AI 호출은 여기서 하지 않는다(DB 트랜잭션·커넥션을 붙잡지 않도록 {@link ChatStreamer}가 트랜잭션 밖에서 호출한다).
 * 대화는 항상 사용자가 먼저 시작한다(AI가 먼저 말하지 않는다). 질문·답변·피드백 요약은 시스템 프롬프트에 맥락으로 담긴다.
 */
@Service
public class ChatService {

	// 답변 하나에서 사용자가 보낼 수 있는 메시지 수. 대화가 길어질수록 이력 전체를 매번 AI에 보내므로 비용과 남용을
	// 함께 막는 한도다
	static final int MAX_USER_MESSAGES = 5;
	static final int MAX_CONTENT_LENGTH = 500;

	/**
	 * AI 호출 전에 검증을 마치고 만든 한 번의 대화 차례. userContent는 이번에 보낸 사용자 메시지(앞뒤 공백을 뺀 값)다.
	 * expectedLastMessageId는 준비할 때 본 마지막 메시지 id(대화가 비어 있었다면 null)로, 저장할 때 그사이 다른 요청이
	 * 대화를 바꾸지 않았는지 확인하는 기준이다.
	 * feedbackAttempt는 준비할 때 본 피드백 시도 번호로, 그사이 답변이 수정되지 않았는지(수정하면 번호가 올라가고 대화가 지워진다)
	 * 저장할 때 확인하는 기준이다. 대화가 비어 있던 첫 호출은 마지막 메시지 id만으로는 수정을 알 수 없어서 필요하다.
	 * systemPrompt는 역할 안내와 답변 맥락(질문·답변·피드백 요약)이 담긴 시스템 프롬프트다.
	 */
	public record PreparedTurn(String answerId, String userContent, String expectedLastMessageId,
		int feedbackAttempt, String systemPrompt, List<ChatTurn> turns) {
	}

	private final UserRepository userRepository;
	private final AnswerRepository answerRepository;
	private final ChatMessageRepository chatMessageRepository;
	private final AnswerFeedbackItemRepository feedbackItemRepository;
	private final QuestionRepository questionRepository;
	private final AiUsageLogRepository usageLogRepository;
	private final AiCostCalculator costCalculator;
	private final ChatPromptBuilder promptBuilder;

	public ChatService(UserRepository userRepository, AnswerRepository answerRepository,
		ChatMessageRepository chatMessageRepository, AnswerFeedbackItemRepository feedbackItemRepository,
		QuestionRepository questionRepository, AiUsageLogRepository usageLogRepository,
		AiCostCalculator costCalculator, ChatPromptBuilder promptBuilder) {
		this.userRepository = userRepository;
		this.answerRepository = answerRepository;
		this.chatMessageRepository = chatMessageRepository;
		this.feedbackItemRepository = feedbackItemRepository;
		this.questionRepository = questionRepository;
		this.usageLogRepository = usageLogRepository;
		this.costCalculator = costCalculator;
		this.promptBuilder = promptBuilder;
	}

	@Transactional(readOnly = true)
	public ChatHistoryResponse getHistory(String userId, String answerId) {
		requireActiveUser(userId);
		findOwned(userId, answerId);
		List<ChatMessageResponse> messages = chatMessageRepository.findByAnswerIdOrderByIdAsc(answerId).stream()
			.map(ChatMessageResponse::of).toList();
		return new ChatHistoryResponse(messages);
	}

	/**
	 * 검증 순서: 길이(400) → 본인 답변(403) → 피드백 완료(409 FEEDBACK_NOT_READY) → 빈 메시지(400)·한도(409).
	 * 모든 호출에 content가 필요하다(1~500자). AI가 먼저 말하지 않으므로 대화는 항상 사용자 메시지로 시작한다.
	 * 이력의 첫 턴이 AI 응답이면(AI가 먼저 질문을 던지던 예전 방식으로 저장된 대화) 그 턴은 AI에 보내지 않는다.
	 */
	@Transactional(readOnly = true)
	public PreparedTurn prepare(String userId, String answerId, String rawContent) {
		String content = ChatContent.normalize(rawContent);
		if (content.length() > MAX_CONTENT_LENGTH) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "메시지는 " + MAX_CONTENT_LENGTH + "자 이하로 입력해주세요.");
		}
		// NUL(U+0000)은 PostgreSQL text에 저장할 수 없어서, 거르지 않으면 AI 응답을 다 받은 뒤 저장에서 실패해 토큰만 쓴다
		if (ChatContent.containsNul(content)) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, ChatContent.INVALID_CHARACTER_MESSAGE);
		}
		requireActiveUser(userId);
		Answer answer = findOwned(userId, answerId);
		if (answer.getFeedbackStatus() != FeedbackStatus.COMPLETED) {
			throw new ApiException(ErrorCode.FEEDBACK_NOT_READY, "피드백이 아직 준비되지 않아 대화를 시작할 수 없습니다.");
		}
		if (content.isEmpty()) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "메시지를 입력해주세요.");
		}

		List<ChatMessage> history = chatMessageRepository.findByAnswerIdOrderByIdAsc(answerId);
		long userMessages = history.stream().filter(message -> message.getRole() == ChatRole.USER).count();
		if (userMessages >= MAX_USER_MESSAGES) {
			throw new ApiException(ErrorCode.CHAT_LIMIT_EXCEEDED);
		}

		Question question = questionRepository.findById(answer.getQuestionId())
			.orElseThrow(() -> new IllegalStateException("대화에 쓸 질문이 없습니다: " + answer.getQuestionId()));
		List<ChatTurn> turns = new ArrayList<>();
		for (ChatMessage message : history) {
			turns.add(message.getRole() == ChatRole.USER
				? ChatTurn.user(promptBuilder.userMessage(message.getContent()))
				: ChatTurn.assistant(message.getContent()));
		}
		turns.add(ChatTurn.user(promptBuilder.userMessage(content)));
		String lastMessageId = history.isEmpty() ? null : history.get(history.size() - 1).getId();
		return new PreparedTurn(answerId, content, lastMessageId, answer.getFeedbackAttempt(),
			answerContext(question, answer), ChatTurn.startingWithUser(turns));
	}

	/**
	 * 준비한 대화를 {@link ChatStreamer}가 스트리밍할 수 있는 형태로 바꾼다(저장과 사용량 기록은 이 서비스가 한다).
	 * service는 스프링이 만든 프록시여야 한다. 이 클래스 안의 this로 commit을 부르면 프록시를 거치지 않아
	 * {@code @Transactional}이 적용되지 않으므로, 프록시를 가진 호출자(컨트롤러)가 자기 서비스를 넘겨서 정적으로 만든다.
	 */
	public static StreamableChat streamable(ChatService service, PreparedTurn turn) {
		return new StreamableChat() {
			@Override
			public String logKey() {
				return "answer=" + turn.answerId();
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
			public ChatMessageResponse commit(String userId, ChatReply reply, BooleanSupplier claimWrite) {
				return service.commit(userId, turn, reply, claimWrite);
			}

			@Override
			public void recordUsage(TokenUsage usage) {
				service.recordUsage(turn.answerId(), usage);
			}
		};
	}

	/**
	 * AI 응답이 모두 도착한 뒤에 사용자 메시지와 AI 메시지를 한 트랜잭션으로 저장하고 사용량을 기록한다.
	 * 호출이 실패하면 아무것도 저장하지 않으므로 사용자는 같은 메시지를 그대로 다시 보낼 수 있다.
	 * 답변 행을 잠근 뒤 "준비할 때 본 마지막 메시지가 아직 마지막인지" 확인해서, 같은 답변에 동시에 온 요청이
	 * 서로의 대화를 덮어쓰거나 한도를 넘기지 못하게 한다(나중에 저장하려는 쪽은 409 CHAT_CONFLICT).
	 * claimWrite는 잠금을 얻고 검증을 마친 뒤, 첫 저장 직전에 한 번 호출된다. false를 돌려주면(받는 쪽이 이미 종료됨)
	 * 아무것도 저장하지 않고 {@link ChatStreamAbortedException}을 던진다. true를 돌려준 뒤에는 저장이 유지된다.
	 * 종료 알림과 쓰기 시작이 같은 원자적 전환(CAS)을 두고 겨루므로, 종료가 쓰기 전에 확정되면 저장되지 않는 것이 보장된다.
	 */
	@Transactional
	public ChatMessageResponse commit(String userId, PreparedTurn turn, ChatReply reply, BooleanSupplier claimWrite) {
		requireActiveUser(userId);
		Answer answer = answerRepository.findByIdForUpdate(turn.answerId())
			.filter(found -> found.getUserId().equals(userId))
			.orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
		// 이 대화를 준비한 뒤 답변이 수정됐다면(시도 번호가 올라감) 옛 답변을 보고 만든 응답이므로 저장하지 않는다
		if (answer.getFeedbackAttempt() != turn.feedbackAttempt()) {
			throw new ApiException(ErrorCode.CHAT_CONFLICT);
		}
		String lastMessageId = chatMessageRepository.findFirstByAnswerIdOrderByIdDesc(turn.answerId())
			.map(ChatMessage::getId).orElse(null);
		if (!Objects.equals(lastMessageId, turn.expectedLastMessageId())) {
			throw new ApiException(ErrorCode.CHAT_CONFLICT);
		}

		if (!claimWrite.getAsBoolean()) {
			throw new ChatStreamAbortedException("저장하기 전에 연결이 종료되었습니다.", null);
		}

		// 사용자 메시지를 먼저 저장해서 ULID(저장 순서)가 사용자 → AI 순서가 되게 한다
		chatMessageRepository.saveAndFlush(ChatMessage.builder()
			.answer(answer).role(ChatRole.USER).content(turn.userContent()).build());
		ChatMessage assistant = chatMessageRepository.saveAndFlush(ChatMessage.builder()
			.answer(answer).role(ChatRole.ASSISTANT).content(reply.text().trim()).build());
		saveUsage(turn.answerId(), reply.usage());
		return ChatMessageResponse.of(assistant);
	}

	// AI 응답을 못 썼지만(빈 응답 등) 토큰은 이미 쓴 경우의 사용량 기록. 토큰 정보가 없으면 남기지 않는다
	@Transactional
	public void recordUsage(String answerId, TokenUsage usage) {
		saveUsage(answerId, usage);
	}

	private void saveUsage(String answerId, TokenUsage usage) {
		if (usage == null) {
			return;
		}
		usageLogRepository.save(AiUsageLog.builder()
			.answerId(answerId)
			.feature(AiFeature.CHAT)
			.promptTokens(usage.promptTokens())
			.completionTokens(usage.completionTokens())
			.estimatedCostUsd(costCalculator.estimate(usage))
			.build());
	}

	// 질문, 사용자 답변, AI 피드백 요약(맞은 부분·빠뜨린 부분·개념 오류의 사유)으로 시스템 프롬프트를 만든다
	private String answerContext(Question question, Answer answer) {
		List<String> correct = new ArrayList<>();
		List<String> missing = new ArrayList<>();
		List<String> wrong = new ArrayList<>();
		for (AnswerFeedbackItem item : feedbackItemRepository.findByAnswerIdOrderByIdAsc(answer.getId())) {
			switch (item.getJudgment()) {
				case CORRECT -> correct.add(item.getReason());
				case MISSING -> missing.add(item.getReason());
				case WRONG -> wrong.add(item.getReason());
				default -> {
					// UNCERTAIN은 판단 보류라 요약에 넣지 않는다
				}
			}
		}
		return promptBuilder.answerChatSystemPrompt(question.getContent(), answer.getContent(), correct, missing, wrong);
	}

	// Access Token은 DB를 확인하지 않으므로, 토큰이 유효해도 그 사이 탈퇴(soft delete)한 계정일 수 있다.
	// 이 경우 인증이 유효하지 않은 것으로 본다(다른 API와 같은 처리)
	private void requireActiveUser(String userId) {
		if (!userRepository.existsByIdAndDeletedAtIsNull(userId)) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
	}

	// 없는 답변·삭제된 답변·남의 답변은 모두 같은 403이다(답변 존재 여부를 알려주지 않기 위해)
	private Answer findOwned(String userId, String answerId) {
		return answerRepository.findByIdAndDeletedAtIsNull(answerId)
			.filter(answer -> answer.getUserId().equals(userId))
			.orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
	}
}
