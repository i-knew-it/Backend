package com.example.iknewit.note;

import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.note.dto.NoteResponse;
import com.example.iknewit.user.UserRepository;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 학습 노트 조회와 재생성. 둘 다 본인 답변의 노트만 대상이다.
 */
@Service
public class NoteService {

	private final UserRepository userRepository;
	private final AnswerRepository answerRepository;
	private final LearningNoteRepository noteRepository;
	private final ApplicationEventPublisher eventPublisher;

	public NoteService(UserRepository userRepository, AnswerRepository answerRepository,
		LearningNoteRepository noteRepository, ApplicationEventPublisher eventPublisher) {
		this.userRepository = userRepository;
		this.answerRepository = answerRepository;
		this.noteRepository = noteRepository;
		this.eventPublisher = eventPublisher;
	}

	/**
	 * 노트 조회. 남의·없는·삭제된 답변은 같은 403이고, 내 답변인데 노트가 아직 없으면(학습 완료 전이거나 이 기능 이전에 완료)
	 * 404 NOTE_NOT_FOUND다. PENDING·FAILED면 content는 null이다.
	 */
	@Transactional(readOnly = true)
	public NoteResponse getNote(String userId, String answerId) {
		requireActiveUser(userId);
		requireOwnedAnswer(userId, answerId);
		LearningNote note = noteRepository.findByAnswerId(answerId)
			.orElseThrow(() -> new ApiException(ErrorCode.NOTE_NOT_FOUND));
		return toResponse(note);
	}

	/**
	 * 노트 재생성: FAILED일 때만 PENDING으로 되돌리고 생성을 다시 시작한다. 선점은 한 번의 조건부 UPDATE라서 동시에 여러 번
	 * 눌러도 한 요청만 시작된다. 생성은 커밋 뒤에 시작된다(리스너가 AFTER_COMMIT).
	 */
	@Transactional
	public NoteResponse regenerate(String userId, String answerId) {
		requireActiveUser(userId);
		requireOwnedAnswer(userId, answerId);
		int claimed = noteRepository.claimRegenerate(answerId, userId, NoteStatus.FAILED, NoteStatus.PENDING,
			Instant.now());
		// 선점 UPDATE가 영속성 컨텍스트를 비우므로 아래 조회는 DB의 최신 값이다
		LearningNote current = noteRepository.findByAnswerId(answerId)
			.orElseThrow(() -> new ApiException(ErrorCode.NOTE_NOT_FOUND));
		if (claimed == 0) {
			// FAILED가 아니면(생성 중·이미 완료·다른 요청이 먼저 선점) 다시 만들 수 없다
			throw new ApiException(ErrorCode.NOTE_NOT_REGENERABLE);
		}
		eventPublisher.publishEvent(new NoteRequested(answerId));
		return toResponse(current);
	}

	private NoteResponse toResponse(LearningNote note) {
		return new NoteResponse(note.getAnswerId(), note.getStatus(),
			note.getStatus() == NoteStatus.COMPLETED ? note.getContent() : null);
	}

	// Access Token은 DB를 확인하지 않으므로, 토큰이 유효해도 그 사이 탈퇴(soft delete)한 계정일 수 있다.
	// 이 경우 인증이 유효하지 않은 것으로 본다(다른 API와 같은 처리)
	private void requireActiveUser(String userId) {
		if (!userRepository.existsByIdAndDeletedAtIsNull(userId)) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
	}

	// 없는 답변·삭제된 답변·남의 답변은 모두 같은 403이다(답변 존재 여부를 알려주지 않기 위해)
	private void requireOwnedAnswer(String userId, String answerId) {
		answerRepository.findByIdAndDeletedAtIsNull(answerId)
			.filter(answer -> answer.getUserId().equals(userId))
			.orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
	}
}
