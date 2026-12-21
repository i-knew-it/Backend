package com.example.iknewit.answer;

import com.example.iknewit.answer.dto.ChatHistoryResponse;
import com.example.iknewit.answer.dto.ChatRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Tag(name = "답변 채팅", description = "피드백 화면에서 여는, 이 답변의 질문·답변·피드백을 AI가 알고 있는 채팅")
@RestController
@RequestMapping("/answers/{answerId}/chat")
public class ChatController {

	private final ChatService chatService;
	private final ChatStreamer chatStreamer;

	public ChatController(ChatService chatService, ChatStreamer chatStreamer) {
		this.chatService = chatService;
		this.chatStreamer = chatStreamer;
	}

	@Operation(summary = "답변 채팅 기록 조회",
		description = "이 답변의 채팅 대화를 오래된 것부터 돌려줍니다. 채팅창을 닫았다 다시 열거나 새로고침한 뒤 대화를 복구하는 용도입니다. "
			+ "삭제된 답변이나 남의 답변은 같은 403입니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공 (대화가 없으면 messages가 빈 배열)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(내 답변이 아니거나 없는·삭제된 답변)")
	@GetMapping
	public ChatHistoryResponse history(@AuthenticationPrincipal String userId, @PathVariable String answerId) {
		return chatService.getHistory(userId, answerId);
	}

	@Operation(summary = "답변 채팅 메시지 전송 (SSE 스트리밍)",
		description = "AI 피드백이 COMPLETED인 답변에서, 그 답변의 질문·답변·피드백을 아는 AI와 대화합니다. 응답은 text/event-stream이며 "
			+ "이벤트는 token({\"text\"}: AI 응답 조각), done(저장된 AI 메시지 {\"id\",\"role\",\"content\",\"createdAt\"}), "
			+ "error({\"code\",\"message\"}) 세 가지입니다. 브라우저의 EventSource는 POST를 지원하지 않으므로 fetch로 스트림을 읽어야 합니다. "
			+ "**사용자가 먼저 입력합니다. AI가 먼저 말을 걸지 않으므로 모든 호출에 content(1~500자)가 필요합니다**(본문이 없거나 비어 있으면 400). "
			+ "답변당 사용자 메시지는 5개까지입니다. "
			+ "AI 호출이 실패하거나 저장이 시작되기 전에 연결이 끊기면 아무것도 저장하지 않으므로 같은 메시지를 그대로 다시 보내면 됩니다. "
			+ "다만 응답을 모두 받은 직후에 끊기면 응답을 못 받았어도 저장됐을 수 있으니, 다시 보내기 전에 GET으로 대화 기록을 확인하세요(그대로 재전송하면 중복 저장되어 5개 한도를 더 씁니다). "
			+ "사용자당 진행 중인 스트림은 1개입니다. 스트림이 시작되기 전의 오류(400/401/403/409/429/503)는 일반 JSON 에러 응답이고, 시작된 뒤의 오류는 error 이벤트입니다.")
	@ApiResponse(responseCode = "200", description = "스트림 시작 (text/event-stream)")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(본문이 없거나 빈 메시지, 500자 초과)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(내 답변이 아니거나 없는·삭제된 답변)")
	@ApiResponse(responseCode = "409", description = "FEEDBACK_NOT_READY(피드백이 아직 COMPLETED가 아님), CHAT_LIMIT_EXCEEDED(사용자 메시지 5개 소진)")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS(이 사용자의 스트림이 이미 진행 중. 응답이 끝난 뒤 다시 보내면 됨)")
	@ApiResponse(responseCode = "503", description = "AI_CHAT_FAILED(서버 전체의 동시 스트림 한도 초과. 잠시 뒤 다시 시도)")
	@PostMapping
	public ResponseEntity<SseEmitter> send(@AuthenticationPrincipal String userId, @PathVariable String answerId,
		@RequestBody(required = false) ChatRequest request) {
		// 검증과 대화 구성은 스트림을 열기 전에 끝내서, 오류를 HTTP 상태 코드로 돌려준다
		ChatService.PreparedTurn turn = chatService.prepare(userId, answerId, request == null ? null : request.content());
		SseEmitter emitter = chatStreamer.start(userId, ChatService.streamable(chatService, turn));
		// no-cache와 X-Accel-Buffering: no는 중간 프록시(Nginx 등)가 스트림을 모아서 보내지 않게 하는 헤더다
		return ResponseEntity.ok()
			.contentType(MediaType.TEXT_EVENT_STREAM)
			.header("Cache-Control", "no-cache")
			.header("X-Accel-Buffering", "no")
			.body(emitter);
	}
}
