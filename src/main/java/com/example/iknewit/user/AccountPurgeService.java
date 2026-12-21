package com.example.iknewit.user;

import com.example.iknewit.group.GroupOwnership;
import com.example.iknewit.storage.StorageCleanup;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴 유예가 끝난 계정 1건의 데이터를 완전히 지운다(명세 F-10 "계정 삭제: 전체"). 복구할 수 없다.
 * 외래키 순서대로(답변의 자식 → 답변 → 사용자의 나머지 → 사용자) 지우고, 한 계정을 한 트랜잭션으로 지운다(중간에 실패하면
 * 그 계정은 그대로 남아 다음 실행에 다시 시도된다).
 * 남기는 것: ai_usage_logs(비용 로그). user_id가 없고 answer_id는 소프트 참조라 개인을 알아볼 수 없다.
 * 메일 인증번호(email_codes)는 여기서 지우지 않는다: 이메일로만 묶여 있어서, 유예가 끝난 뒤 같은 이메일로 새로 만든 계정의
 * 코드까지 지울 수 있기 때문이다. 이전 계정의 코드는 탈퇴할 때 이미 무효가 됐고, 매일 정리(AccountPurgeScheduler)가
 * 만료되고 발송 윈도우가 지난 행을 지운다.
 */
@Service
public class AccountPurgeService {

	// answers의 자식 → answers → 그 밖에 users를 참조하는 테이블(study_cards는 answer_id로 answers를 참조하므로 answers의 자식으로 지운다). 새 테이블이 users·answers를 참조하면 여기에 추가해야 한다
	// (빠뜨리면 외래키 위반으로 그 계정의 삭제가 계속 실패하고 오류 로그가 남는다. AccountDeletionApiTest가 DB의 외래키와 대조한다)
	static final List<String> ANSWER_CHILD_TABLES = List.of(
		"answer_feedback_items", "chat_messages", "learning_notes", "study_cards");
	static final List<String> USER_CHILD_TABLES = List.of(
		"answers", "daily_question_assignments", "user_levels", "user_streaks",
		"refresh_tokens", "password_reset_tokens", "user_fcm_tokens", "user_notification_settings",
		"notification_logs", "free_chat_messages", "free_chat_daily_usage", "group_pokes", "group_feed_reactions", "group_feed_items", "group_members");

	private final UserRepository userRepository;
	private final JdbcTemplate jdbcTemplate;
	private final StorageCleanup storageCleanup;
	private final GroupOwnership groupOwnership;

	public AccountPurgeService(UserRepository userRepository, JdbcTemplate jdbcTemplate, StorageCleanup storageCleanup,
		GroupOwnership groupOwnership) {
		this.userRepository = userRepository;
		this.jdbcTemplate = jdbcTemplate;
		this.storageCleanup = storageCleanup;
		this.groupOwnership = groupOwnership;
	}

	/** 유예가 끝난 계정(오래된 순, 최대 limit건). */
	@Transactional(readOnly = true)
	public List<UserRepository.PurgeTarget> findTargets(Instant cutoff, int limit) {
		return userRepository.findPurgeTargets(cutoff, PageRequest.of(0, limit));
	}

	/**
	 * after 다음부터의 대상(키셋). 한 번의 실행 안에서 지우지 못한 계정을 건너뛰고 뒤의 계정을 계속 처리하는 데 쓴다.
	 * 지우지 못한 계정은 다음 실행에서 처음부터 다시 시도된다.
	 */
	@Transactional(readOnly = true)
	public List<UserRepository.PurgeTarget> findTargetsAfter(Instant cutoff, UserRepository.PurgeTarget after,
		int limit) {
		return userRepository.findPurgeTargetsAfter(cutoff, after.getDeletedAt(), after.getId(),
			PageRequest.of(0, limit));
	}

	/**
	 * 계정 1건을 완전히 지운다. 행을 잠그고 아직 유예가 끝난 상태인지 다시 확인한다(목록을 읽은 뒤 복구됐으면 지우지 않는다.
	 * 복구도 같은 행을 잠그므로 둘이 겹치지 않는다). 지웠으면 true.
	 */
	@Transactional
	public boolean purge(String userId, Instant cutoff) {
		Optional<User> target = userRepository.findPurgeTargetForUpdate(userId, cutoff);
		if (target.isEmpty()) {
			return false;
		}
		// 내가 방장인 그룹은 남은 멤버에게 넘기거나(없으면 그룹 삭제) 한 뒤에 멤버 행을 지운다
		groupOwnership.onAccountPurged(userId);
		for (String table : ANSWER_CHILD_TABLES) {
			jdbcTemplate.update("delete from " + table + " where answer_id in (select id from answers where user_id = ?)",
				userId);
		}
		for (String table : USER_CHILD_TABLES) {
			jdbcTemplate.update("delete from " + table + " where user_id = ?", userId);
		}
		jdbcTemplate.update("delete from users where id = ?", userId);
		// 프로필 이미지 파일은 계정 삭제가 커밋된 뒤에 지운다(롤백되면 그대로 둔다)
		storageCleanup.register(java.util.Arrays.asList(target.get().getProfileImageKey()), List.of());
		return true;
	}
}
