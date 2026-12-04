package com.example.iknewit.note;

import com.example.iknewit.ai.AiCostCalculator;
import com.example.iknewit.ai.AiFeature;
import com.example.iknewit.ai.AiFeedbackException;
import com.example.iknewit.ai.AiNoteService;
import com.example.iknewit.ai.AiUsageLog;
import com.example.iknewit.ai.AiUsageLogRepository;
import com.example.iknewit.ai.ChatTurn;
import com.example.iknewit.ai.FeedbackAnalysisService;
import com.example.iknewit.ai.NotePromptBuilder;
import com.example.iknewit.ai.NotePromptBuilder.NoteSource;
import com.example.iknewit.ai.NoteResult;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerFeedbackItem;
import com.example.iknewit.answer.AnswerFeedbackItemRepository;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.answer.ChatMessage;
import com.example.iknewit.answer.ChatMessageRepository;
import com.example.iknewit.answer.ChatRole;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 학습 완료한 답변 1건의 학습 노트를 만든다. 노트 행은 학습 완료 트랜잭션에서 PENDING으로 먼저 만들어져 있다.
 * - 읽기(답변·질문·피드백·채팅) → AI 호출 → 결과 저장을 따로 하고, AI 호출은 DB 트랜잭션(커넥션) 밖에서 한다
 * - 결과 저장(내용·상태 + 사용량 로그)은 한 트랜잭션이고, 상태는 PENDING일 때만 바꾸는 조건부 UPDATE다
 * - 호출·응답 오류(토큰 한도로 잘린 응답 포함)는 FAILED로 남기고 답변과 채팅은 그대로 둔다.
 *   응답을 못 쓰더라도 토큰을 썼다면 사용량은 기록한다
 * 비동기 실행은 이 클래스가 아니라 호출하는 {@link NoteGenerator}(커밋 후 @Async 리스너)가 맡는다.
 */
@Service
public class NoteGenerationService {

	private static final Logger log = LoggerFactory.getLogger(NoteGenerationService.class);

	private final LearningNoteRepository noteRepository;
	private final AnswerRepository answerRepository;
	private final QuestionRepository questionRepository;
	private final AnswerFeedbackItemRepository feedbackItemRepository;
	private final ChatMessageRepository chatMessageRepository;
	private final AiUsageLogRepository usageLogRepository;
	private final AiCostCalculator costCalculator;
	private final AiNoteService aiNoteService;
	private final NotePromptBuilder promptBuilder;
	private final TransactionTemplate writeTemplate;
	private final TransactionTemplate readTemplate;

	public NoteGenerationService(LearningNoteRepository noteRepository, AnswerRepository answerRepository,
		QuestionRepository questionRepository, AnswerFeedbackItemRepository feedbackItemRepository,
		ChatMessageRepository chatMessageRepository, AiUsageLogRepository usageLogRepository,
		AiCostCalculator costCalculator, AiNoteService aiNoteService, NotePromptBuilder promptBuilder,
		PlatformTransactionManager transactionManager) {
		this.noteRepository = noteRepository;
		this.answerRepository = answerRepository;
		this.questionRepository = questionRepository;
		this.feedbackItemRepository = feedbackItemRepository;
		this.chatMessageRepository = chatMessageRepository;
		this.usageLogRepository = usageLogRepository;
		this.costCalculator = costCalculator;
		this.aiNoteService = aiNoteService;
		this.promptBuilder = promptBuilder;
		this.writeTemplate = new TransactionTemplate(transactionManager);
		// 입력을 읽는 트랜잭션은 답변 행을 잠그므로(SELECT ... FOR UPDATE) 읽기 전용일 수 없다(PostgreSQL이 거부한다)
		this.readTemplate = new TransactionTemplate(transactionManager);
	}

	public void generateNote(String answerId) {
		Optional<NoteSource> loaded = readTemplate.execute(status -> load(answerId));
		if (loaded == null || loaded.isEmpty()) {
			return;
		}
		NoteSource source = loaded.get();

		NoteResult result;
		try {
			result = aiNoteService.generate(promptBuilder.systemPrompt(), promptBuilder.userPrompt(source));
		} catch (AiFeedbackException e) {
			// 답변 원문·AI 응답·키가 로그에 남지 않도록 고정 문구와 원인 예외의 클래스 이름만 기록한다
			log.warn("AI 노트 생성 실패: answerId={}, reason={}, cause={}", answerId, e.getMessage(),
				FeedbackAnalysisService.causeChain(e));
			recordFailure(answerId, e.getUsage());
			return;
		}
		recordSuccess(answerId, result);
	}

	/**
	 * 생성에 필요한 내용을 읽는다. 대상이 없거나 이미 PENDING이 아니면(다른 작업이 처리함) 비어 있는 값을 돌려준다.
	 * 가장 먼저 답변 행을 잠근다. 채팅 저장(ChatService.commit)도 같은 잠금 아래에서 메시지를 저장하므로, 진행 중인 채팅 저장이
	 * 끝난 뒤에 대화를 읽게 된다. 잠그지 않으면 학습 완료 시각보다 앞서 저장을 시작했지만 아직 커밋되지 않은 메시지를
	 * 처음 생성이 놓치고, 나중의 재생성에서는 읽어서 두 입력이 달라진다. 잠금은 이 읽기 트랜잭션이 끝날 때 풀리고
	 * AI 호출은 그 뒤에 하므로 DB를 붙잡지 않는다. 학습 완료(사용자 행 잠금)와 답변 수정(사용자 행 → 답변 행)과도
	 * 잠금 순서가 겹치지 않아 교착이 없다.
	 */
	private Optional<NoteSource> load(String answerId) {
		Optional<Answer> answer = answerRepository.findByIdForUpdate(answerId);
		if (answer.isEmpty()) {
			log.warn("노트 생성 대상 답변이 없습니다: answerId={}", answerId);
			return Optional.empty();
		}
		Optional<LearningNote> note = noteRepository.findByAnswerId(answerId);
		if (note.isEmpty()) {
			log.warn("노트 생성 대상 노트가 없습니다: answerId={}", answerId);
			return Optional.empty();
		}
		if (note.get().getStatus() != NoteStatus.PENDING) {
			return Optional.empty();
		}
		// 질문이 없으면 노트를 만들 수 없다. 읽기 전용 트랜잭션이라 여기서 상태를 바꾸지 않고 예외를 던지면,
		// 호출하는 NoteGenerator가 예상 밖 오류로 보고 노트를 FAILED로 남긴다
		Question question = questionRepository.findById(answer.get().getQuestionId())
			.orElseThrow(() -> new IllegalStateException("노트 생성에 쓸 질문이 없습니다."));

		List<String> correct = new ArrayList<>();
		List<String> missing = new ArrayList<>();
		List<String> wrong = new ArrayList<>();
		for (AnswerFeedbackItem item : feedbackItemRepository.findByAnswerIdOrderByIdAsc(answerId)) {
			switch (item.getJudgment()) {
				case CORRECT -> correct.add(item.getReason());
				case MISSING -> missing.add(item.getReason());
				case WRONG -> wrong.add(item.getReason());
				default -> {
					// UNCERTAIN은 판단 보류라 노트에 넣지 않는다
				}
			}
		}
		// 노트는 학습 완료 시점의 대화로 만든다. 노트 행이 완료 트랜잭션에서 만들어지므로 그 생성 시각까지의 메시지만 읽는다.
		// 완료 뒤에도 채팅은 계속할 수 있어서, 거르지 않으면 재생성할 때 완료 뒤의 대화가 섞여 처음 생성과 입력이 달라진다
		List<ChatTurn> chat = new ArrayList<>();
		for (ChatMessage message : chatMessageRepository.findByAnswerIdAndCreatedAtLessThanEqualOrderByIdAsc(
			answerId, note.get().getCreatedAt())) {
			chat.add(message.getRole() == ChatRole.USER
				? ChatTurn.user(message.getContent()) : ChatTurn.assistant(message.getContent()));
		}
		return Optional.of(new NoteSource(question.getContent(), answer.get().getContent(), question.getConceptTag(),
			question.getDifficulty().name(), answer.get().getAnsweredDate(), correct, missing, wrong, chat));
	}

	/**
	 * 내용 + 상태(COMPLETED) + 사용량 로그를 한 트랜잭션으로. 상태를 PENDING → COMPLETED로 바꾸는 조건부 UPDATE를 먼저 해서
	 * "이 생성이 아직 노트의 주인인지"를 가린다. 이미 다른 작업이 결과를 남겼다면(0행) 내 내용은 버리고,
	 * AI를 호출해 토큰은 썼으므로 사용량만 기록한다.
	 */
	private void recordSuccess(String answerId, NoteResult result) {
		writeTemplate.executeWithoutResult(status -> {
			int claimed = noteRepository.complete(answerId, NoteStatus.PENDING, NoteStatus.COMPLETED,
				result.content(), Instant.now());
			if (claimed == 0) {
				log.warn("노트 결과를 버렸습니다(이미 다른 작업이 처리함): answerId={}", answerId);
			}
			saveUsage(answerId, result.usage());
		});
	}

	// 실패해도 토큰을 썼다면(잘린 응답 등) 사용량은 남긴다. 호출 자체가 실패했으면 usage가 null이라 남기지 않는다
	private void recordFailure(String answerId, TokenUsage usage) {
		writeTemplate.executeWithoutResult(status -> {
			saveUsage(answerId, usage);
			noteRepository.transition(answerId, NoteStatus.PENDING, NoteStatus.FAILED, Instant.now());
		});
	}

	private void saveUsage(String answerId, TokenUsage usage) {
		if (usage == null) {
			return;
		}
		usageLogRepository.save(AiUsageLog.builder()
			.answerId(answerId)
			.feature(AiFeature.NOTE)
			.promptTokens(usage.promptTokens())
			.completionTokens(usage.completionTokens())
			.estimatedCostUsd(costCalculator.estimate(usage))
			.build());
	}
}
