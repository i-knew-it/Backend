package com.example.iknewit.note;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * 노트 상태는 조건부 UPDATE로만 바꾼다. 생성은 별도 스레드·트랜잭션에서 끝나므로, 엔티티를 읽어 덮어쓰면 다른 작업
 * (재생성 선점, 복구)이 남긴 상태를 되돌릴 수 있다. 바꾼 행 수(1 또는 0)로 "내가 바꿨는지"를 안다.
 * UPDATE 쿼리는 @LastModifiedDate가 적용되지 않아 updated_at을 직접 갱신한다(복구 스케줄러가 이 값을 기준으로 쓴다).
 * enum 값은 리터럴이 아니라 파라미터로 넘긴다(PostgreSQL enum 컬럼에 문자열 리터럴을 쓰면 타입이 맞지 않는다).
 */
public interface LearningNoteRepository extends JpaRepository<LearningNote, String> {

	Optional<LearningNote> findByAnswerId(String answerId);

	boolean existsByAnswerId(String answerId);

	/** from일 때만 to로 바꾸고 content를 저장한다(생성 성공: PENDING → COMPLETED). */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update LearningNote n set n.status = :to, n.content = :content, n.updatedAt = :now "
		+ "where n.answerId = :answerId and n.status = :from")
	int complete(@Param("answerId") String answerId, @Param("from") NoteStatus from, @Param("to") NoteStatus to,
		@Param("content") String content, @Param("now") Instant now);

	/** from일 때만 to로 바꾼다(생성 실패: PENDING → FAILED). */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update LearningNote n set n.status = :to, n.updatedAt = :now "
		+ "where n.answerId = :answerId and n.status = :from")
	int transition(@Param("answerId") String answerId, @Param("from") NoteStatus from, @Param("to") NoteStatus to,
		@Param("now") Instant now);

	/**
	 * 재생성을 선점한다: 내 노트가 from(FAILED)일 때만 to(PENDING)로 되돌린다. 한 번의 UPDATE라 더블클릭·동시 요청에도
	 * 한 요청만 1을 돌려받는다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update LearningNote n set n.status = :to, n.content = null, n.updatedAt = :now "
		+ "where n.answerId = :answerId and n.userId = :userId and n.status = :from")
	int claimRegenerate(@Param("answerId") String answerId, @Param("userId") String userId,
		@Param("from") NoteStatus from, @Param("to") NoteStatus to, @Param("now") Instant now);

	/**
	 * updated_at이 cutoff보다 오래된 from(PENDING) 노트를 to(FAILED)로 바꾼다. 서버 재시작 등으로 생성이 끊겨
	 * PENDING에 갇힌 노트를 사용자가 재생성할 수 있는 상태로 풀어 주는 용도다. 바꾼 행 수를 돌려준다.
	 */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update LearningNote n set n.status = :to, n.updatedAt = :now "
		+ "where n.status = :from and n.updatedAt < :cutoff")
	int transitionStale(@Param("from") NoteStatus from, @Param("to") NoteStatus to, @Param("cutoff") Instant cutoff,
		@Param("now") Instant now);
}
