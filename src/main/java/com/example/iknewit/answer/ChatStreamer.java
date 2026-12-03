package com.example.iknewit.answer;

import com.example.iknewit.ai.AiChatService;
import com.example.iknewit.ai.AiFeedbackException;
import com.example.iknewit.ai.ChatPromptBuilder;
import com.example.iknewit.ai.ChatReply;
import com.example.iknewit.ai.ChatStreamAbortedException;
import com.example.iknewit.ai.FeedbackAnalysisService;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.dto.ChatMessageResponse;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 꼬리 질문 AI 응답을 SSE로 스트리밍한다. 이벤트는 세 가지다.
 * - token: AI 응답 조각 {"text": "..."} (줄바꿈이 SSE 형식을 깨지 않도록 JSON으로 감싼다)
 * - done: 저장된 AI 메시지 {"id", "role", "content", "createdAt"}
 * - error: 실패 {"code", "message"} (스트림이 시작된 뒤의 실패는 HTTP 상태가 아니라 이 이벤트로 알린다)
 * 스트림이 시작되기 전의 검증 실패(400/401/403/409)는 이 클래스에 오기 전에 일반 JSON 에러 응답으로 끝난다.
 *
 * 전용 스레드 풀에서 돈다. 풀을 스프링 빈으로 등록하지 않는 이유: Executor 빈이 하나라도 있으면 Boot가 기본 작업
 * 실행기를 만들지 않아서, @Async(AI 피드백 분석, 메일 발송)가 이 풀을 쓰게 되기 때문이다.
 * 풀이 가득 차면(동시 스트림 한도 초과) 큐에 쌓지 않고 바로 거절해서 요청 스레드와 AI 비용이 불어나지 않게 한다.
 */
@Component
public class ChatStreamer {

	private static final Logger log = LoggerFactory.getLogger(ChatStreamer.class);

	// 스트림 전체의 최대 시간. AI 응답은 보통 10초 안쪽이고, 조각 사이 정지는 AI 호출 쪽에서 30초로 끊는다
	private static final long STREAM_TIMEOUT_MS = 120_000L;

	/** token 이벤트의 데이터 */
	public record TokenEvent(String text) {
	}

	/** error 이벤트의 데이터 */
	public record ErrorEvent(String code, String message) {
	}

	private final AiChatService aiChatService;
	private final ChatService chatService;
	private final ChatPromptBuilder promptBuilder;
	private final ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

	public ChatStreamer(AiChatService aiChatService, ChatService chatService, ChatPromptBuilder promptBuilder) {
		this.aiChatService = aiChatService;
		this.chatService = chatService;
		this.promptBuilder = promptBuilder;
		executor.setThreadNamePrefix("chat-stream-");
		executor.setCorePoolSize(4);
		executor.setMaxPoolSize(16);
		executor.setQueueCapacity(0);
		executor.initialize();
	}

	@PreDestroy
	void shutdown() {
		executor.shutdown();
	}

	/**
	 * 스트림을 시작한다. AI 호출과 저장은 별도 스레드에서 하고, 컨트롤러는 돌려받은 emitter를 그대로 응답으로 쓴다.
	 */
	public SseEmitter start(String userId, ChatService.PreparedTurn turn) {
		SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
		AtomicBoolean closed = new AtomicBoolean(false);
		// 클라이언트가 연결을 끊거나 시간이 지나면 닫힘 표시를 해서, 진행 중인 AI 호출이 다음 조각에서 중단되게 한다
		emitter.onCompletion(() -> closed.set(true));
		emitter.onTimeout(() -> {
			closed.set(true);
			emitter.complete();
		});
		emitter.onError(error -> closed.set(true));
		try {
			executor.execute(() -> run(emitter, closed, userId, turn));
		} catch (RejectedExecutionException e) {
			// 동시에 진행 중인 스트림이 한도를 넘었다
			throw new ApiException(ErrorCode.AI_CHAT_FAILED);
		}
		return emitter;
	}

	private void run(SseEmitter emitter, AtomicBoolean closed, String userId, ChatService.PreparedTurn turn) {
		ChatReply reply = null;
		try {
			reply = aiChatService.stream(promptBuilder.systemPrompt(), turn.turns(),
				piece -> send(emitter, closed, "token", new TokenEvent(piece)));
			if (closed.get()) {
				// 끝까지 받기 전에 클라이언트가 떠났다: 대화에 저장하지 않는다(받은 응답을 사용자가 보지 못했다)
				return;
			}
			ChatMessageResponse saved = chatService.commit(userId, turn, reply);
			send(emitter, closed, "done", saved);
			emitter.complete();
		} catch (ChatStreamAbortedException e) {
			// 클라이언트가 연결을 끊었다. 저장하지 않았고(또는 이미 저장됐다면 대화 기록 조회로 확인할 수 있다) 조용히 끝낸다
			log.info("꼬리 질문 스트림 중단(클라이언트 연결 종료): answerId={}", turn.answerId());
		} catch (ApiException e) {
			// 저장 단계의 충돌(CHAT_CONFLICT) 등. AI는 이미 호출해서 토큰을 썼으므로 사용량은 남긴다
			if (reply != null) {
				recordUsageQuietly(turn.answerId(), reply.usage());
			}
			fail(emitter, e.getErrorCode(), e.getMessage());
		} catch (AiFeedbackException e) {
			// 답변 원문·AI 응답·키가 로그에 남지 않도록 고정 문구와 원인 예외의 클래스 이름만 기록한다
			log.warn("꼬리 질문 AI 호출 실패: answerId={}, reason={}, cause={}", turn.answerId(), e.getMessage(),
				FeedbackAnalysisService.causeChain(e));
			recordUsageQuietly(turn.answerId(), e.getUsage());
			fail(emitter, ErrorCode.AI_CHAT_FAILED, ErrorCode.AI_CHAT_FAILED.getMessage());
		} catch (RuntimeException e) {
			log.error("꼬리 질문 처리 중 예상 밖의 오류: answerId={}, error={}", turn.answerId(), e.getClass().getSimpleName());
			fail(emitter, ErrorCode.AI_CHAT_FAILED, ErrorCode.AI_CHAT_FAILED.getMessage());
		}
	}

	// 응답을 저장하지 못했지만 토큰을 이미 쓴 경우(빈 응답, 저장 충돌 등)의 사용량. 토큰 정보가 없으면 남기지 않는다.
	// 기록 실패가 사용자에게 보이는 실패가 되지 않게 삼킨다
	private void recordUsageQuietly(String answerId, TokenUsage usage) {
		if (usage == null) {
			return;
		}
		try {
			chatService.recordUsage(answerId, usage);
		} catch (RuntimeException ignored) {
			log.error("꼬리 질문 사용량 기록 실패: answerId={}", answerId);
		}
	}

	// 스트림이 시작된 뒤의 실패는 error 이벤트로 알리고 닫는다
	private void fail(SseEmitter emitter, ErrorCode code, String message) {
		try {
			emitter.send(SseEmitter.event().name("error")
				.data(new ErrorEvent(code.name(), message), MediaType.APPLICATION_JSON));
		} catch (IOException | IllegalStateException ignored) {
			// 이미 끊긴 연결이면 알릴 곳이 없다
		}
		try {
			emitter.complete();
		} catch (RuntimeException ignored) {
			// 이미 완료된 emitter
		}
	}

	// 닫힌 연결에 보내려 하면 ChatStreamAbortedException으로 AI 호출을 즉시 끊는다
	private void send(SseEmitter emitter, AtomicBoolean closed, String name, Object data) {
		if (closed.get()) {
			throw new ChatStreamAbortedException("연결이 이미 닫혔습니다.", null);
		}
		try {
			emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
		} catch (IOException | IllegalStateException e) {
			closed.set(true);
			throw new ChatStreamAbortedException("이벤트를 보내지 못했습니다.", e);
		}
	}
}
