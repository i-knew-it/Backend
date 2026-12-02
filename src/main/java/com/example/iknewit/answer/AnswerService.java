package com.example.iknewit.answer;

import com.example.iknewit.answer.dto.AnswerRequest;
import com.example.iknewit.answer.dto.AnswerResponse;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.question.DailyQuestionAssignmentRepository;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.LocalDate;
import java.time.ZoneId;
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
	private final ApplicationEventPublisher eventPublisher;

	public AnswerService(UserRepository userRepository, AnswerRepository answerRepository,
		DailyQuestionAssignmentRepository assignmentRepository, ApplicationEventPublisher eventPublisher) {
		this.userRepository = userRepository;
		this.answerRepository = answerRepository;
		this.assignmentRepository = assignmentRepository;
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
		eventPublisher.publishEvent(new AnswerSubmitted(answer.getId(), answer.getFeedbackRetryCount()));
		return AnswerResponse.of(answer);
	}
}
