package com.example.iknewit.answer;

import com.example.iknewit.answer.dto.AnswerRequest;
import com.example.iknewit.answer.dto.AnswerResponse;
import com.example.iknewit.answer.dto.FeedbackResponse;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.question.DailyQuestionAssignmentRepository;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnswerService {

	// 앞뒤 공백을 뺀 길이 기준
	private static final int MIN_CONTENT_LENGTH = 10;

	private final UserRepository userRepository;
	private final AnswerRepository answerRepository;
	private final DailyQuestionAssignmentRepository assignmentRepository;
	private final AnswerFeedbackItemRepository feedbackItemRepository;
	private final ChatMessageRepository chatMessageRepository;
	private final ApplicationEventPublisher eventPublisher;

	public AnswerService(UserRepository userRepository, AnswerRepository answerRepository,
		DailyQuestionAssignmentRepository assignmentRepository, AnswerFeedbackItemRepository feedbackItemRepository,
		ChatMessageRepository chatMessageRepository, ApplicationEventPublisher eventPublisher) {
		this.userRepository = userRepository;
		this.answerRepository = answerRepository;
		this.assignmentRepository = assignmentRepository;
		this.feedbackItemRepository = feedbackItemRepository;
		this.chatMessageRepository = chatMessageRepository;
		this.eventPublisher = eventPublisher;
	}

	/**
	 * 답변을 먼저 저장하고(트랜잭션 커밋) 그 뒤에 AI 분석을 시작시킨다.
	 * 분석은 커밋 후 별도 스레드·트랜잭션에서 돌기 때문에, 분석이 실패해도 저장된 답변은 영향을 받지 않는다.
	 */
	@Transactional
	public AnswerResponse submit(String userId, AnswerRequest request) {
		String content = request.content().trim();
		if (content.length() < MIN_CONTENT_LENGTH) {
			throw new ApiException(ErrorCode.ANSWER_TOO_SHORT);
		}

		// 사용자 행을 잠가 같은 사용자의 동시 제출을 한 번에 하나씩 처리한다(더블클릭에도 1건만 저장)
		// Access Token은 DB를 확인하지 않으므로 그 사이 탈퇴한 계정이면 인증이 유효하지 않은 것으로 본다
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		// "오늘"은 서버(UTC) 날짜가 아니라 사용자의 타임존 기준 날짜다
		LocalDate today = LocalDate.now(ZoneId.of(user.getTimezone()));

		if (answerRepository.existsByUserIdAndAnsweredDateAndDeletedAtIsNull(userId, today)) {
			throw new ApiException(ErrorCode.ALREADY_ANSWERED_TODAY);
		}
		// 오늘 내게 배정된 질문에만 답할 수 있다. 다른 날 질문이나 남에게 배정된 질문은 같은 403이다(존재 여부를 알려주지 않음)
		if (!assignmentRepository.existsByUserIdAndQuestionIdAndAssignedDate(userId, request.questionId(), today)) {
			throw new ApiException(ErrorCode.FORBIDDEN);
		}

		Answer answer = answerRepository.save(Answer.builder()
			.userId(userId)
			.questionId(request.questionId())
			.content(content)
			.answeredDate(today)
			.build());
		// 리스너가 AFTER_COMMIT에 실행되므로 답변이 커밋된 뒤에만 분석이 시작된다
		eventPublisher.publishEvent(new AnswerSubmitted(answer.getId(), answer.getFeedbackAttempt()));
		return AnswerResponse.of(answer);
	}

	/**
	 * 내 답변을 새 내용으로 고치고 AI 분석을 처음부터 다시 시작한다(하루 한 번 제출 규칙은 그대로, 새 답변을 쌓는 게 아니다).
	 * - 학습을 완료하기 전까지만 가능하다(완료하면 스트릭이 반영됐으므로 409 ANSWER_ALREADY_COMPLETED). 분석 중(PENDING)에도 가능하다
	 * - 기존 피드백 항목과 꼬리 질문 대화를 지우고, 피드백을 PENDING으로 되돌리고, 시도 번호를 올린다
	 *   (옛 내용으로 돌던 분석이 늦게 끝나도 새 답변에 결과를 붙이지 못한다)
	 * - 재시도 3회 한도에는 세지 않고 초기화하지도 않는다. 수정 횟수 상한은 없다
	 * 사용자 행 → 답변 행 순서로 잠근다: 같은 사용자의 학습 완료(사용자 행을 잠금)와 직렬화되어 "완료된 답변이 수정되는" 일이
	 * 없고, 꼬리 질문 저장(답변 행을 잠금)과도 직렬화된다. 잠금 순서가 일정해서 교착이 없다.
	 */
	@Transactional
	public FeedbackResponse edit(String userId, String answerId, String rawContent) {
		String content = rawContent.trim();
		if (content.length() < MIN_CONTENT_LENGTH) {
			throw new ApiException(ErrorCode.ANSWER_TOO_SHORT);
		}
		// Access Token은 DB를 확인하지 않으므로 그 사이 탈퇴한 계정이면 인증이 유효하지 않은 것으로 본다
		userRepository.findByIdForUpdate(userId).orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		// 없는 답변·삭제된 답변·남의 답변은 모두 같은 403이다(답변 존재 여부를 알려주지 않기 위해)
		Answer answer = answerRepository.findByIdForUpdate(answerId)
			.filter(found -> found.getUserId().equals(userId))
			.orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
		if (answer.getStatus() == AnswerStatus.COMPLETED) {
			throw new ApiException(ErrorCode.ANSWER_ALREADY_COMPLETED);
		}

		feedbackItemRepository.deleteByAnswerId(answerId);
		chatMessageRepository.deleteByAnswerId(answerId);
		int changed = answerRepository.reviseContent(answerId, userId, content, FeedbackStatus.PENDING,
			AnswerStatus.COMPLETED, Instant.now());
		if (changed == 0) {
			// 잠금을 잡은 뒤 확인했으므로 일어나지 않아야 하지만, 일어난다면 아무것도 바뀌지 않은 것으로 거절한다
			throw new ApiException(ErrorCode.ANSWER_ALREADY_COMPLETED);
		}
		// UPDATE가 영속성 컨텍스트를 비우므로 아래 조회는 DB의 최신 값이다
		Answer current = answerRepository.findByIdAndDeletedAtIsNull(answerId)
			.orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
		// 리스너가 AFTER_COMMIT에 실행되므로 수정이 커밋된 뒤에만 새 분석이 시작된다
		eventPublisher.publishEvent(new AnswerSubmitted(answerId, current.getFeedbackAttempt()));
		return AnswerFeedbackService.toResponse(current, List.of());
	}
}
