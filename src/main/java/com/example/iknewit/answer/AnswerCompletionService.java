package com.example.iknewit.answer;

import com.example.iknewit.answer.dto.CompleteResponse;
import com.example.iknewit.card.StudyCardService;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.note.LearningNote;
import com.example.iknewit.note.LearningNoteRepository;
import com.example.iknewit.group.GroupFeedService;
import com.example.iknewit.note.NoteRequested;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserStreak;
import com.example.iknewit.user.UserStreakRepository;
import com.example.iknewit.user.dto.StreakResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 학습 완료. 답변의 학습 상태(status)를 COMPLETED로 바꾸고 스트릭에 학습한 날을 반영하며, 학습 노트 생성을 요청한다.
 */
@Service
public class AnswerCompletionService {

	private final UserRepository userRepository;
	private final AnswerRepository answerRepository;
	private final UserStreakRepository userStreakRepository;
	private final LearningNoteRepository noteRepository;
	private final ApplicationEventPublisher eventPublisher;
	private final StudyCardService cardService;
	private final GroupFeedService groupFeedService;

	public AnswerCompletionService(UserRepository userRepository, AnswerRepository answerRepository,
		UserStreakRepository userStreakRepository, LearningNoteRepository noteRepository,
		ApplicationEventPublisher eventPublisher, StudyCardService cardService, GroupFeedService groupFeedService) {
		this.groupFeedService = groupFeedService;
		this.userRepository = userRepository;
		this.answerRepository = answerRepository;
		this.userStreakRepository = userStreakRepository;
		this.noteRepository = noteRepository;
		this.eventPublisher = eventPublisher;
		this.cardService = cardService;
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
			markCompleted(userId, answer);
		}
		UserStreak streak = findOrCreateStreak(userId);
		return new CompleteResponse(answerId, AnswerStatus.COMPLETED, StreakResponse.of(streak, today));
	}

	/**
	 * 이탈 자동 완료. 사용자가 완료 버튼을 누르지 않고 떠난 답변만 완료하고, 완료했으면 true, 건너뛰었으면 false를 돌려준다.
	 * 스케줄러는 조회 시점의 스냅샷으로 대상을 고르는데, 사용자 행 잠금을 얻기까지 사이에 답변을 수정했을 수 있다
	 * (수정하면 피드백 확인 시각이 비워지고 피드백이 다시 PENDING이 된다). 그래서 잠금을 얻은 뒤 답변을 다시 읽어
	 * 피드백 확인 시각이 있고 cutoff보다 이전일 때만 완료한다. 이 확인은 자동 완료에만 적용하고,
	 * 사용자가 직접 누르는 완료({@link #complete})는 그대로다. 완료하면 스트릭 반영과 노트 요청은 명시적 완료와 같다.
	 * 대상이 사라졌거나(탈퇴·삭제) 이미 완료됐으면 에러 없이 건너뛴다.
	 */
	@Transactional
	public boolean autoComplete(String userId, String answerId, Instant cutoff) {
		if (userRepository.findByIdForUpdate(userId).isEmpty()) {
			return false;
		}
		Answer answer = answerRepository.findByIdAndDeletedAtIsNull(answerId)
			.filter(found -> found.getUserId().equals(userId))
			.orElse(null);
		if (answer == null || answer.getStatus() == AnswerStatus.COMPLETED
			|| answer.getFeedbackStatus() != FeedbackStatus.COMPLETED) {
			return false;
		}
		Instant viewedAt = answer.getFeedbackViewedAt();
		if (viewedAt == null || !viewedAt.isBefore(cutoff)) {
			return false;
		}
		return markCompleted(userId, answer);
	}

	/**
	 * 조건부 UPDATE로 "내가 완료 처리했는지"를 가려서 스트릭이 두 번 반영되지 않게 하고, 처음 완료 처리한 쪽만
	 * 스트릭을 반영하고 노트를 요청하고 스터디 카드를 만든다(같은 질문의 카드가 있으면 최신 답변으로 갱신).
	 * 이 UPDATE가 영속성 컨텍스트를 비우므로 스트릭은 그 뒤에 읽는다.
	 */
	private boolean markCompleted(String userId, Answer answer) {
		int changed = answerRepository.transitionLearningStatus(answer.getId(), answer.getStatus(), AnswerStatus.COMPLETED);
		if (changed == 1) {
			UserStreak streak = findOrCreateStreak(userId);
			int before = streak.getCurrentStreak();
			streak.recordLearning(answer.getAnsweredDate());
			requestNote(userId, answer.getId());
			cardService.recordLearning(userId, answer, Instant.now());
			// 스터디 그룹 활동 피드(학습 완료·스트릭 달성). 스트릭이 바뀌지 않은 완료(지난 날 답변을 뒤늦게 완료 등)는 달성 소식이 없다
			Integer reached = streak.getCurrentStreak() != before ? streak.getCurrentStreak() : null;
			groupFeedService.onLearned(userId, answer.getQuestionId(), reached);
		}
		return changed == 1;
	}

	/**
	 * 학습 노트 생성을 요청한다: 노트 행을 PENDING으로 만들고(완료 직후 조회가 PENDING을 줄 수 있게, 같은 트랜잭션)
	 * 생성 신호를 발행한다. 신호는 이 트랜잭션이 커밋된 뒤에만 별도 스레드로 전달되므로, 노트 생성이 실패하거나 느려도
	 * 이미 커밋된 학습 완료와 스트릭에는 영향이 없다. 명시적 완료와 이탈 자동 완료가 모두 이 지점을 지나고,
	 * "처음 완료 처리한 쪽만"(조건부 UPDATE가 1행) 들어오므로 노트는 답변당 하나다.
	 */
	private void requestNote(String userId, String answerId) {
		if (!noteRepository.existsByAnswerId(answerId)) {
			// 완료 트랜잭션 안에서 바로 반영해서, 노트 행 문제(제약 위반 등)가 커밋 시점이 아니라 이 자리에서 드러나게 한다
			noteRepository.saveAndFlush(LearningNote.builder().answerId(answerId).userId(userId).build());
		}
		eventPublisher.publishEvent(new NoteRequested(answerId));
	}

	// 스트릭 행은 온보딩 때 만들어지지만, 없으면 만든다(온보딩 이전 데이터 등)
	private UserStreak findOrCreateStreak(String userId) {
		return userStreakRepository.findByUserId(userId)
			.orElseGet(() -> userStreakRepository.save(UserStreak.builder().userId(userId).build()));
	}
}
