package com.example.iknewit.user;

import com.example.iknewit.auth.emailcode.EmailCodeService;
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
 */
@Service
public class AccountPurgeService {

	// answers의 자식 → answers → 그 밖에 users를 참조하는 테이블. 새 테이블이 users·answers를 참조하면 여기에 추가해야 한다
	// (빠뜨리면 외래키 위반으로 그 계정의 삭제가 계속 실패하고 오류 로그가 남는다. AccountDeletionApiTest가 DB의 외래키와 대조한다)
	static final List<String> ANSWER_CHILD_TABLES = List.of(
		"answer_feedback_items", "chat_messages", "learning_notes");
	static final List<String> USER_CHILD_TABLES = List.of(
		"answers", "study_cards", "daily_question_assignments", "user_levels", "user_streaks",
		"refresh_tokens", "password_reset_tokens", "user_fcm_tokens", "user_notification_settings",
		"notification_logs", "free_chat_messages", "free_chat_daily_usage");

	private final UserRepository userRepository;
	private final EmailCodeService emailCodeService;
	private final JdbcTemplate jdbcTemplate;

	public AccountPurgeService(UserRepository userRepository, EmailCodeService emailCodeService,
		JdbcTemplate jdbcTemplate) {
		this.userRepository = userRepository;
		this.emailCodeService = emailCodeService;
		this.jdbcTemplate = jdbcTemplate;
	}

	/** 유예가 끝난 계정 id(오래된 순, 최대 limit건). */
	@Transactional(readOnly = true)
	public List<String> findTargets(Instant cutoff, int limit) {
		return userRepository.findPurgeTargets(cutoff, PageRequest.of(0, limit));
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
		for (String table : ANSWER_CHILD_TABLES) {
			jdbcTemplate.update("delete from " + table + " where answer_id in (select id from answers where user_id = ?)",
				userId);
		}
		for (String table : USER_CHILD_TABLES) {
			jdbcTemplate.update("delete from " + table + " where user_id = ?", userId);
		}
		String email = target.get().getEmail();
		if (email != null) {
			emailCodeService.deleteAll(email);
		}
		jdbcTemplate.update("delete from users where id = ?", userId);
		return true;
	}
}
