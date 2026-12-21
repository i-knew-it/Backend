package com.example.iknewit.note;

import com.example.iknewit.note.dto.NoteResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "노트", description = "학습 완료 후 AI가 자동으로 만드는 마크다운 학습 노트")
@RestController
@RequestMapping("/notes/{answerId}")
public class NoteController {

	private final NoteService noteService;

	public NoteController(NoteService noteService) {
		this.noteService = noteService;
	}

	@Operation(summary = "학습 노트 조회",
		description = "학습을 완료하면 서버가 노트 생성을 시작합니다. status가 PENDING이면 생성 중이므로 프론트가 주기적으로 조회하고, "
			+ "COMPLETED면 content(마크다운)가 담깁니다. PENDING·FAILED일 때 content는 null입니다. FAILED면 재생성할 수 있습니다. "
			+ "학습을 완료하지 않은 답변(또는 이 기능 이전에 완료한 답변)은 노트가 없어 404 NOTE_NOT_FOUND입니다. "
			+ "남의 답변이나 없는·삭제된 답변은 같은 403입니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공 (PENDING / COMPLETED / FAILED)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(내 답변이 아니거나 없는·삭제된 답변)")
	@ApiResponse(responseCode = "404", description = "NOTE_NOT_FOUND(내 답변이지만 노트가 아직 없음)")
	@GetMapping
	public NoteResponse get(@AuthenticationPrincipal String userId, @PathVariable String answerId) {
		return noteService.getNote(userId, answerId);
	}

	@Operation(summary = "학습 노트 재생성",
		description = "생성이 실패(FAILED)한 노트를 다시 만듭니다. 횟수 제한은 없지만 FAILED일 때만 가능하고, "
			+ "응답은 status가 PENDING인 노트이며 이후 조회로 결과를 확인합니다.")
	@ApiResponse(responseCode = "202", description = "재생성 시작 (status: PENDING)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(내 답변이 아니거나 없는·삭제된 답변)")
	@ApiResponse(responseCode = "404", description = "NOTE_NOT_FOUND(내 답변이지만 노트가 아직 없음)")
	@ApiResponse(responseCode = "409", description = "NOTE_NOT_REGENERABLE(FAILED가 아님: 생성 중이거나 이미 완료)")
	@PostMapping("/regenerate")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public NoteResponse regenerate(@AuthenticationPrincipal String userId, @PathVariable String answerId) {
		return noteService.regenerate(userId, answerId);
	}
}
