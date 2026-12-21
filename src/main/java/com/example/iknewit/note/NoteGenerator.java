package com.example.iknewit.note;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 학습 완료(또는 재생성 선점)가 커밋된 뒤(AFTER_COMMIT) 요청과 분리된 스레드(@Async)에서 노트 생성을 시작한다.
 * - 완료 트랜잭션과 완전히 분리되어 있어, 여기서 무슨 일이 생겨도 이미 커밋된 학습 완료는 되돌려지지 않는다
 * - 생성 서비스가 처리하지 못한 예상 밖의 오류도 예외로 새어 나가지 않고 노트 상태를 FAILED로 남긴다
 */
@Component
public class NoteGenerator {

	private static final Logger log = LoggerFactory.getLogger(NoteGenerator.class);

	private final NoteGenerationService generationService;
	private final LearningNoteRepository noteRepository;

	public NoteGenerator(NoteGenerationService generationService, LearningNoteRepository noteRepository) {
		this.generationService = generationService;
		this.noteRepository = noteRepository;
	}

	@Async
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onNoteRequested(NoteRequested event) {
		generate(event.answerId());
	}

	void generate(String answerId) {
		try {
			generationService.generateNote(answerId);
		} catch (RuntimeException e) {
			// 답변 원문이나 AI 응답이 로그에 남지 않도록 예외 메시지는 찍지 않고 종류만 기록
			log.error("노트 생성 중 예상 밖의 오류: answerId={}, error={}", answerId, e.getClass().getSimpleName());
			markFailed(answerId);
		}
	}

	private void markFailed(String answerId) {
		try {
			// 아직 PENDING일 때만 FAILED로 바꾼다. 다른 작업이 이미 결과를 남겼다면(0행) 덮어쓰지 않는다
			noteRepository.transition(answerId, NoteStatus.PENDING, NoteStatus.FAILED, Instant.now());
		} catch (RuntimeException e) {
			log.error("노트 실패 상태 저장 실패: answerId={}, error={}", answerId, e.getClass().getSimpleName());
		}
	}
}
