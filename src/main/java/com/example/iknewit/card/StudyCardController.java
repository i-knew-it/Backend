package com.example.iknewit.card;

import com.example.iknewit.card.dto.CardListResponse;
import com.example.iknewit.card.dto.CardResponse;
import com.example.iknewit.card.dto.CardStatusRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "스터디 카드", description = "학습을 완료한 오늘의 질문 카드 조회와 다시 보기·이해했어요 표시")
@RestController
@RequestMapping("/cards")
public class StudyCardController {

	private final StudyCardService cardService;

	public StudyCardController(StudyCardService cardService) {
		this.cardService = cardService;
	}

	@Operation(summary = "스터디 카드 목록",
		description = "학습을 완료한 오늘의 질문은 맞든 틀리든 카드가 됩니다(질문당 1장, 같은 질문을 다시 풀면 최신 답변으로 갱신, "
			+ "자유 채팅은 포함하지 않음). 앞면은 question과 conceptTag, 뒷면은 keyPoints(핵심 답변)와 마지막으로 풀었을 때의 "
			+ "correct(맞게 설명한 부분)·mistakes(빠뜨리거나 틀린 부분)입니다. 순서는 다시 보기 → 빠뜨림·오류가 있던 카드 → "
			+ "다 맞은 카드 → 이해했어요이고, 같은 묶음 안에서는 최근에 학습한 순입니다. 다음 페이지는 nextCursor를 cursor로 보냅니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공 (카드가 없으면 items가 빈 배열)")
	@ApiResponse(responseCode = "400",
		description = "VALIDATION_ERROR(지원하지 않는 분야, limit이 1~50 밖, 잘못된 cursor)")
	@GetMapping
	public CardListResponse list(@AuthenticationPrincipal String userId,
		@Parameter(description = "분야 필터 (13개 분야 중 하나)", example = "DB")
		@RequestParam(required = false) String conceptTag,
		@Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략)")
		@RequestParam(required = false) String cursor,
		@Parameter(description = "페이지 크기 (1~50, 기본 20)", example = "20")
		@RequestParam(required = false) String limit) {
		return cardService.getCards(userId, conceptTag, cursor, limit);
	}

	@Operation(summary = "카드 상태 변경",
		description = "status: REVIEW_AGAIN(다시 보기, 목록 맨 앞) / UNDERSTOOD(이해했어요, 목록 맨 뒤) / DEFAULT(표시 해제). "
			+ "같은 질문을 다시 풀어 빠뜨림·오류가 나오면 이해했어요였던 카드는 DEFAULT로 돌아갑니다. 바뀐 카드를 돌려줍니다.")
	@ApiResponse(responseCode = "200", description = "변경 성공")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(status가 없거나 허용되지 않는 값)")
	@ApiResponse(responseCode = "403", description = "FORBIDDEN(남의 카드이거나 없는 카드)")
	@PatchMapping("/{cardId}/status")
	public CardResponse changeStatus(@AuthenticationPrincipal String userId, @PathVariable String cardId,
		@RequestBody(required = false) CardStatusRequest request) {
		return cardService.changeStatus(userId, cardId, request);
	}
}
