package com.example.iknewit.chat;

import com.example.iknewit.answer.ChatStreamer;
import com.example.iknewit.answer.dto.ChatHistoryResponse;
import com.example.iknewit.answer.dto.ChatRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Tag(name = "자유 채팅", description = "홈·히스토리 등 피드백 화면이 아닌 곳에서 여는, 답변 맥락 없는 범용 AI 채팅")
@RestController
@RequestMapping("/chat")
public class FreeChatController {

	private final FreeChatService freeChatService;
	private final ChatStreamer chatStreamer;
	private final FreeChatUsageLimiter usageLimiter;

	public FreeChatController(FreeChatService freeChatService, ChatStreamer chatStreamer,
		FreeChatUsageLimiter usageLimiter) {
		this.freeChatService = freeChatService;
		this.chatStreamer = chatStreamer;
		this.usageLimiter = usageLimiter;
	}

	@Operation(summary = "자유 채팅 기록 조회",
		description = "내 자유 채팅의 최근 50개 메시지를 오래된 것부터 돌려줍니다. 사용자당 대화가 하나로 이어지고, "
			+ "채팅창을 닫았다 다시 열거나 새로고침한 뒤 대화를 복구하는 용도입니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공 (대화가 없으면 messages가 빈 배열)")
	@GetMapping
	public ChatHistoryResponse history(@AuthenticationPrincipal String userId) {
		return freeChatService.getHistory(userId);
	}

	@Operation(summary = "자유 채팅 메시지 전송 (SSE 스트리밍)",
		description = "답변 맥락 없이 AI와 자유롭게 대화합니다. 피드백 화면에서는 이 API가 아니라 답변 채팅(POST /answers/:answerId/chat)을 쓰세요. "
			+ "응답은 text/event-stream이며 이벤트는 token({\"text\"}: AI 응답 조각), done(저장된 AI 메시지 "
			+ "{\"id\",\"role\",\"content\",\"createdAt\"}), error({\"code\",\"message\"}) 세 가지입니다. 브라우저의 EventSource는 POST를 "
			+ "지원하지 않으므로 fetch로 스트림을 읽어야 합니다. **사용자가 먼저 입력합니다. AI가 먼저 말을 걸지 않으므로 "
			+ "모든 호출에 content(1~500자)가 필요합니다.** AI에는 최근 20개 메시지만 보내며 저장은 전부 합니다. "
			+ "**하루 사용 한도(기본 30회, 사용자 타임존 기준 날짜)가 있고**, 한도를 넘으면 AI를 부르지 않고 429 CHAT_DAILY_LIMIT_EXCEEDED입니다. "
			+ "한도는 AI를 부르기 전에 세므로 실패하거나 중간에 끊긴 호출도 횟수에 포함됩니다(진행 중인 스트림이 있어서 거절된 요청은 포함되지 않음). "
			+ "AI 호출이 실패하거나 저장이 시작되기 전에 연결이 끊기면 아무것도 저장하지 않으므로, **오늘 남은 횟수가 있으면** 같은 메시지를 "
			+ "그대로 다시 보내면 됩니다. 실패한 호출도 횟수를 쓰므로 그 호출로 마지막 횟수를 썼다면 다시 보내도 429 CHAT_DAILY_LIMIT_EXCEEDED이고, "
			+ "횟수가 없으면 사용자 타임존 기준 다음 날짜까지 기다려야 합니다. "
			+ "다만 응답을 모두 받은 직후에 끊기면 응답을 못 받았어도 저장됐을 수 있으니, 다시 보내기 전에 GET으로 대화 기록을 확인하세요. "
			+ "사용자당 진행 중인 스트림은 1개입니다(답변 채팅과 합쳐서). 스트림이 시작되기 전의 오류(400/401/429/503)는 일반 JSON 에러 응답이고, "
			+ "시작된 뒤의 오류는 error 이벤트입니다.")
	@ApiResponse(responseCode = "200", description = "스트림 시작 (text/event-stream)")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(본문이 없거나 빈 메시지, 500자 초과)")
	@ApiResponse(responseCode = "429", description = "CHAT_DAILY_LIMIT_EXCEEDED(오늘의 사용 한도 소진. 하루 30회, 사용자 타임존 기준 날짜가 바뀌면 풀림) 또는 TOO_MANY_REQUESTS(이 사용자의 스트림이 이미 진행 중. 응답이 끝난 뒤 다시 보내면 됨)")
	@ApiResponse(responseCode = "503", description = "AI_CHAT_FAILED(서버 전체의 동시 스트림 한도 초과. 잠시 뒤 다시 시도)")
	@PostMapping
	public ResponseEntity<SseEmitter> send(@AuthenticationPrincipal String userId,
		@RequestBody(required = false) ChatRequest request) {
		// 검증과 대화 구성은 스트림을 열기 전에 끝내서, 오류를 HTTP 상태 코드로 돌려준다
		FreeChatService.PreparedFreeTurn turn = freeChatService.prepare(userId, request == null ? null : request.content());
		// 일일 한도: 검증을 통과한 요청만 AI를 부르기 전에 횟수를 예약한다(검증에 실패한 요청은 횟수를 쓰지 않는다).
		// 예약은 스트림 슬롯을 얻은 직후에 일어난다(ChatStreamer.Admission): 진행 중인 스트림이 있어서 거절될 요청은 예약을
		// 하지 않고, 같은 사용자의 예약이 겹치지 않는다. 한도를 넘었으면 AI를 부르지 않고 429로 거절하고, 서버 전체의 동시
		// 스트림 한도 초과(503)로 스트림을 시작하지 못하면 AI를 부르지 않았으므로 예약을 되돌린다
		ChatStreamer.Admission admission = () -> {
			Optional<FreeChatUsageLimiter.Reservation> reservation = usageLimiter.reserve(userId);
			return () -> reservation.ifPresent(usageLimiter::release);
		};
		SseEmitter emitter = chatStreamer.start(userId, FreeChatService.streamable(freeChatService, userId, turn), admission);
		// no-cache와 X-Accel-Buffering: no는 중간 프록시(Nginx 등)가 스트림을 모아서 보내지 않게 하는 헤더다
		return ResponseEntity.ok()
			.contentType(MediaType.TEXT_EVENT_STREAM)
			.header("Cache-Control", "no-cache")
			.header("X-Accel-Buffering", "no")
			.body(emitter);
	}
}
