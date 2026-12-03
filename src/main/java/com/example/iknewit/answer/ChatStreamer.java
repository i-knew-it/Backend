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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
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

	/**
	 * 스트림 하나의 진행 상태. OPEN(진행 중) → CLOSED(저장 전에 종료됨) 또는 WRITING(저장을 시작함)으로만 바뀌고,
	 * 한 번 바뀌면 되돌아가지 않는다. 종료 알림과 저장 시작이 같은 전환을 두고 겨루므로 둘 중 하나만 이긴다.
	 */
	private enum StreamState {
		OPEN, WRITING, CLOSED
	}

	private final AiChatService aiChatService;
	private final ChatService chatService;
	private final ChatPromptBuilder promptBuilder;
	private final ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
	// 지금 스트림을 진행 중인 사용자. 사용자당 1개만 허용한다
	private final Set<String> inFlightUsers = ConcurrentHashMap.newKeySet();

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

	// 지금 처리 중인 스트림 작업 수. 테스트가 작업이 모두 끝났는지 확인하는 용도
	int activeStreams() {
		return executor.getActiveCount();
	}

	/**
	 * 스트림을 시작한다. AI 호출과 저장은 별도 스레드에서 하고, 컨트롤러는 돌려받은 emitter를 그대로 응답으로 쓴다.
	 */
	public SseEmitter start(String userId, ChatService.PreparedTurn turn) {
		return start(userId, turn, new SseEmitter(STREAM_TIMEOUT_MS));
	}

	/**
	 * 테스트에서 전송 실패 같은 상황을 만들 수 있도록 emitter를 받는 시작 지점. 운영 코드는 위 메서드만 쓴다.
	 */
	SseEmitter start(String userId, ChatService.PreparedTurn turn, SseEmitter emitter) {
		// 한 사용자가 동시에 여러 스트림을 열어 전용 풀을 독차지하거나 같은 질문으로 AI를 여러 번 부르지 못하게,
		// 사용자당 진행 중인 스트림은 1개로 제한한다(AI 호출 전에 거절). 서버 메모리 기준이라 서버를 늘리면 Redis 등이 필요하다
		if (!inFlightUsers.add(userId)) {
			throw new ApiException(ErrorCode.TOO_MANY_REQUESTS, "이미 진행 중인 대화가 있습니다. 응답이 끝난 뒤 다시 보내주세요.");
		}
		AtomicReference<StreamState> state = new AtomicReference<>(StreamState.OPEN);
		// 클라이언트가 연결을 끊거나 시간이 지나면 저장 전(OPEN)일 때만 CLOSED로 바꿔서, 진행 중인 AI 호출이 다음 조각에서
		// 중단되고 저장도 하지 않게 한다. 이미 저장을 시작했다면(WRITING) 바뀌지 않고 저장은 유지된다
		emitter.onCompletion(() -> state.compareAndSet(StreamState.OPEN, StreamState.CLOSED));
		emitter.onTimeout(() -> {
			state.compareAndSet(StreamState.OPEN, StreamState.CLOSED);
			emitter.complete();
		});
		emitter.onError(error -> state.compareAndSet(StreamState.OPEN, StreamState.CLOSED));
		// 점유 해제는 여러 곳에서 불러도 한 번만 일어난다. 클라이언트는 done·error 이벤트를 받자마자 다음 메시지를 보낼 수
		// 있으므로, 그 이벤트를 보내기 전에 해제한다(스트림이 완전히 끝난 뒤에 풀면 바로 다음 요청이 429를 받을 수 있다)
		AtomicBoolean released = new AtomicBoolean(false);
		Runnable release = () -> {
			if (released.compareAndSet(false, true)) {
				inFlightUsers.remove(userId);
			}
		};
		try {
			executor.execute(() -> {
				try {
					run(emitter, state, release, userId, turn);
				} finally {
					release.run();
				}
			});
		} catch (RejectedExecutionException e) {
			// 동시에 진행 중인 스트림이 한도를 넘었다
			release.run();
			throw new ApiException(ErrorCode.AI_CHAT_FAILED);
		}
		return emitter;
	}

	private void run(SseEmitter emitter, AtomicReference<StreamState> state, Runnable release, String userId,
		ChatService.PreparedTurn turn) {
		ChatReply reply = null;
		// commit이 끝났는지. 끝났다면 사용량은 commit 안에서 이미 기록됐으므로, 그 뒤의 실패에서는 다시 기록하지 않는다
		boolean committed = false;
		try {
			reply = aiChatService.stream(promptBuilder.systemPrompt(), turn.turns(),
				piece -> send(emitter, state, "token", new TokenEvent(piece)));
			ChatMessageResponse saved;
			try {
				// 저장 직전(잠금을 얻은 뒤)에 OPEN → WRITING을 한 번에 시도한다. 종료 알림이 먼저 CLOSED로 바꿨다면
				// 실패해서 아무것도 저장하지 않는다. 이긴 쪽이 정해지면 그 뒤의 종료는 저장 여부에 영향을 주지 않는다
				saved = chatService.commit(userId, turn, reply,
					() -> state.compareAndSet(StreamState.OPEN, StreamState.WRITING));
			} catch (ChatStreamAbortedException e) {
				// 응답을 끝까지 받았지만 사용자가 떠나서 저장하지 않았다. 토큰은 이미 썼으므로 사용량은 남긴다
				log.info("꼬리 질문 저장 전 연결 종료로 저장하지 않음: answerId={}", turn.answerId());
				recordUsageQuietly(turn.answerId(), reply.usage());
				return;
			}
			committed = true;
			release.run();
			try {
				send(emitter, state, "done", saved);
				emitter.complete();
			} catch (ChatStreamAbortedException e) {
				// 저장은 끝났고 알리지 못했을 뿐이다. 저장을 되돌리지 않으며 대화 기록 조회로 확인할 수 있다
				log.info("꼬리 질문 저장됨, 완료 이벤트 전달 실패: answerId={}", turn.answerId());
			}
		} catch (ChatStreamAbortedException e) {
			// AI 응답을 받는 도중 클라이언트가 연결을 끊었다. 저장하지 않았고 조용히 끝낸다.
			// 끊기기 전에 사용량을 받았다면 토큰은 쓴 것이므로 남긴다(받기 전이면 기록할 값이 없다)
			log.info("꼬리 질문 스트림 중단(클라이언트 연결 종료): answerId={}", turn.answerId());
			recordUsageQuietly(turn.answerId(), e.getUsage());
		} catch (ApiException e) {
			// 저장 단계의 충돌(CHAT_CONFLICT) 등. AI는 이미 호출해서 토큰을 썼으므로 사용량은 남긴다
			if (reply != null && !committed) {
				recordUsageQuietly(turn.answerId(), reply.usage());
			}
			fail(emitter, release, e.getErrorCode(), e.getMessage());
		} catch (AiFeedbackException e) {
			// 답변 원문·AI 응답·키가 로그에 남지 않도록 고정 문구와 원인 예외의 클래스 이름만 기록한다
			log.warn("꼬리 질문 AI 호출 실패: answerId={}, reason={}, cause={}", turn.answerId(), e.getMessage(),
				FeedbackAnalysisService.causeChain(e));
			recordUsageQuietly(turn.answerId(), e.getUsage());
			fail(emitter, release, ErrorCode.AI_CHAT_FAILED, ErrorCode.AI_CHAT_FAILED.getMessage());
		} catch (RuntimeException e) {
			log.error("꼬리 질문 처리 중 예상 밖의 오류: answerId={}, error={}", turn.answerId(), e.getClass().getSimpleName());
			// 응답을 다 받은 뒤 저장 중에 실패했다면(롤백되어 사용량도 남지 않았다) 이미 쓴 토큰을 기록한다
			if (reply != null && !committed) {
				recordUsageQuietly(turn.answerId(), reply.usage());
			}
			fail(emitter, release, ErrorCode.AI_CHAT_FAILED, ErrorCode.AI_CHAT_FAILED.getMessage());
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
	private void fail(SseEmitter emitter, Runnable release, ErrorCode code, String message) {
		release.run();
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

	// 저장 전에 닫힌 연결에 보내려 하면 ChatStreamAbortedException으로 AI 호출을 즉시 끊는다.
	// 저장을 시작한 뒤(WRITING)에는 닫힘 표시가 없어도 보내 보고, 실패하면 전달 실패로만 다룬다
	private void send(SseEmitter emitter, AtomicReference<StreamState> state, String name, Object data) {
		if (state.get() == StreamState.CLOSED) {
			throw new ChatStreamAbortedException("연결이 이미 닫혔습니다.", null);
		}
		try {
			emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
		} catch (IOException | IllegalStateException e) {
			state.compareAndSet(StreamState.OPEN, StreamState.CLOSED);
			throw new ChatStreamAbortedException("이벤트를 보내지 못했습니다.", e);
		}
	}
}
