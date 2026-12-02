package com.example.iknewit.answer;

import com.example.iknewit.answer.dto.CompleteResponse;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserStreak;
import com.example.iknewit.user.UserStreakRepository;
import com.example.iknewit.user.dto.StreakResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 학습 완료. 답변의 학습 상태(status)를 COMPLETED로 바꾸고 스트릭에 학습한 날을 반영한다.
 */
@Service
public class AnswerCompletionService {

	private final UserRepository userRepository;
	private final AnswerRepository answerRepository;
	private final UserStreakRepository userStreakRepository;

	public AnswerCompletionService(UserRepository userRepository, AnswerRepository answerRepository,
		UserStreakRepository userStreakRepository) {
		this.userRepository = userRepository;
		this.answerRepository = answerRepository;
		this.userStreakRepository = userStreakRepository;
	}

	/**
	 * - AI 피드백을 받은 답변(feedback_status=COMPLETED)만 완료할 수 있다. 아니면 409 FEEDBACK_NOT_READY
	 * - 이미 완료된 답변은 에러 없이 같은 응답을 돌려주고 스트릭은 그대로다(더블클릭·새로고침에도 한 번만 반영)
	 * - 스트릭은 완료한 시각이 아니라 답변일(사용자 타임존 기준)로 센다. 나중에 이탈 자동 완료가 자정을 넘겨 실행되어도
	 *   학습한 날로 계산되게 하기 위해서다
	 */
	@Transactional
	public CompleteResponse complete(String userId, String answerId) {
		// 사용자 행을 잠가 같은 사용자의 완료 요청을 한 번에 하나씩 처리한다(스트릭 계산이 겹치지 않게, CLAUDE.md 규칙 8).
		// Access Token은 DB를 확인하지 않으므로 그 사이 탈퇴한 계정이면 인증이 유효하지 않은 것으로 본다
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		// 없는 답변·삭제된 답변·남의 답변은 모두 같은 403이다(답변 존재 여부를 알려주지 않기 위해)
		Answer answer = answerRepository.findByIdAndDeletedAtIsNull(answerId)
			.filter(found -> found.getUserId().equals(userId))
			.orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
		LocalDate today = LocalDate.now(ZoneId.of(user.getTimezone()));

		if (answer.getStatus() != AnswerStatus.COMPLETED) {
			if (answer.getFeedbackStatus() != FeedbackStatus.COMPLETED) {
				throw new ApiException(ErrorCode.FEEDBACK_NOT_READY);
			}
			// 조건부 UPDATE로 "내가 완료 처리했는지"를 가려서 스트릭이 두 번 반영되지 않게 한다.
			// 이 UPDATE가 영속성 컨텍스트를 비우므로 스트릭은 그 뒤에 읽는다
			int changed = answerRepository.transitionLearningStatus(answerId, answer.getStatus(), AnswerStatus.COMPLETED);
			if (changed == 1) {
				findOrCreateStreak(userId).recordLearning(answer.getAnsweredDate());
			}
		}
		UserStreak streak = findOrCreateStreak(userId);
		return new CompleteResponse(answerId, AnswerStatus.COMPLETED, StreakResponse.of(streak, today));
	}

	// 스트릭 행은 온보딩 때 만들어지지만, 없으면 만든다(온보딩 이전 데이터 등)
	private UserStreak findOrCreateStreak(String userId) {
		return userStreakRepository.findByUserId(userId)
			.orElseGet(() -> userStreakRepository.save(UserStreak.builder().userId(userId).build()));
	}
}
