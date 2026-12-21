package com.example.iknewit.note;

import com.example.iknewit.note.dto.NoteExportResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "학습 노트")
@RestController
public class NoteExportController {

	private final NoteExportService exportService;

	public NoteExportController(NoteExportService exportService) {
		this.exportService = exportService;
	}

	// /notes/{answerId}와 경로가 겹치지만 스프링은 변수 없는 경로를 먼저 고른다
	@Operation(summary = "완료된 학습 노트 내보내기 (PDF용)",
		description = "완료된(COMPLETED) 내 학습 노트를 답변일 오름차순으로 모두 내려줍니다. 각 항목은 answerId, answeredDate, conceptTag, "
			+ "difficulty, question(질문 원문), content(노트 마크다운)입니다. 생성 중·실패한 노트와 삭제된 답변의 노트는 빠집니다. "
			+ "프론트가 화면에 그린 뒤 PDF로 저장하세요. 노트가 없으면 notes가 빈 배열입니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@GetMapping("/notes/export")
	public NoteExportResponse export(@AuthenticationPrincipal String userId) {
		return exportService.export(userId);
	}
}
