package com.example.iknewit.note;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.note.dto.ExportedNote;
import com.example.iknewit.note.dto.NoteExportResponse;
import com.example.iknewit.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 완료된 학습 노트 내보내기(마이페이지 PDF용). 생성 중·실패한 노트와 삭제된 답변의 노트는 빼고 답변일 오름차순으로 준다.
 * 노트는 하나가 수 KB라 1년 치를 한 번에 내려줘도 수 MB 안쪽이어서 페이지를 나누지 않는다.
 */
@Service
public class NoteExportService {

	private final UserRepository userRepository;
	private final EntityManager entityManager;

	public NoteExportService(UserRepository userRepository, EntityManager entityManager) {
		this.userRepository = userRepository;
		this.entityManager = entityManager;
	}

	@Transactional(readOnly = true)
	public NoteExportResponse export(String userId) {
		if (userRepository.findByIdAndDeletedAtIsNull(userId).isEmpty()) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
		return new NoteExportResponse(entityManager.createQuery("select new com.example.iknewit.note.dto.ExportedNote("
				+ "a.id, a.answeredDate, q.conceptTag, q.difficulty, q.content, n.content) "
				+ "from LearningNote n join Answer a on a.id = n.answerId join Question q on q.id = a.questionId "
				+ "where n.userId = :userId and a.userId = :userId and a.deletedAt is null and n.status = :completed "
				+ "order by a.answeredDate asc, a.id asc", ExportedNote.class)
			.setParameter("userId", userId)
			.setParameter("completed", NoteStatus.COMPLETED)
			.getResultList());
	}
}
