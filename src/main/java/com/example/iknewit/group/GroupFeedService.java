package com.example.iknewit.group;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.group.GroupFeedRepository.FeedRow;
import com.example.iknewit.group.dto.GroupAttendanceResponse.GroupStreakResponse;
import com.example.iknewit.group.dto.GroupFeedResponse;
import com.example.iknewit.group.dto.GroupFeedResponse.ActorResponse;
import com.example.iknewit.group.dto.GroupFeedResponse.FeedItemResponse;
import com.example.iknewit.group.dto.GroupFeedResponse.ReactionResponse;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserService;
import com.github.f4b6a3.ulid.UlidCreator;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 스터디 그룹 3단계: 활동 피드와 응원 리액션.
 * - 소식은 서버가 만든다. 학습 완료가 처음 처리되는 순간(AnswerCompletionService.markCompleted, 같은 트랜잭션) 내가 속한
 *   그룹마다 "학습 완료"(분야 표시, 답변 내용·정답 여부는 싣지 않음)를 쌓고, 개인 스트릭이 3·7·14·30·50·100일이 되면
 *   "개인 스트릭 달성", 그룹 스트릭이 오늘 그 일수가 되면 "그룹 스트릭 달성"(그룹·날짜당 한 번)을 쌓는다
 * - 리액션은 👏·🔥·💪를 종류마다 켜고 끈다(멱등). 멤버만 보고 누를 수 있다
 * - 30일 지난 소식은 매일 지운다(GroupFeedCleanupScheduler)
 */
@Service
public class GroupFeedService {

	static final Set<Integer> MILESTONES = Set.of(3, 7, 14, 30, 50, 100);
	private static final Pattern ULID = Pattern.compile("[0-9A-HJKMNP-TV-Z]{26}");
	private static final int DEFAULT_LIMIT = 20;
	private static final int MAX_LIMIT = 50;

	private final GroupFeedRepository feedRepository;
	private final GroupMemberRepository memberRepository;
	private final StudyGroupRepository groupRepository;
	private final GroupActivityService activityService;
	private final UserRepository userRepository;
	private final UserService userService;
	private final JdbcTemplate jdbcTemplate;

	public GroupFeedService(GroupFeedRepository feedRepository, GroupMemberRepository memberRepository,
		StudyGroupRepository groupRepository, GroupActivityService activityService, UserRepository userRepository,
		UserService userService, JdbcTemplate jdbcTemplate) {
		this.feedRepository = feedRepository;
		this.memberRepository = memberRepository;
		this.groupRepository = groupRepository;
		this.activityService = activityService;
		this.userRepository = userRepository;
		this.userService = userService;
		this.jdbcTemplate = jdbcTemplate;
	}

	// ---------- 소식 쌓기 ----------

	/**
	 * 학습 완료가 처음 처리됐을 때 학습 완료 트랜잭션 안에서 부른다. reachedStreak은 이번 완료로 개인 스트릭이 새로 된 값이고
	 * 바뀌지 않았으면 null이다(같은 날 두 번째 완료, 지난 날 답변을 뒤늦게 완료). 그룹이 없으면 아무것도 하지 않는다.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void onLearned(String userId, String questionId, Integer reachedStreak) {
		List<String> groupIds = memberRepository.findGroupIdsByUserId(userId);
		if (groupIds.isEmpty()) {
			return;
		}
		String conceptTag = jdbcTemplate.query("select concept_tag from questions where id = ?",
			rs -> rs.next() ? rs.getString(1) : null, questionId);
		LocalDate today = activityService.today();
		boolean personalMilestone = reachedStreak != null && MILESTONES.contains(reachedStreak);
		for (String groupId : groupIds) {
			feedRepository.insert(newId(), groupId, userId, GroupFeedType.LEARNED, conceptTag, null, today);
			if (personalMilestone) {
				feedRepository.insert(newId(), groupId, userId, GroupFeedType.STREAK_MILESTONE, null, reachedStreak, today);
			}
			// 오늘을 채운 순간에만 확인하면 되지만, 채운 뒤의 완료도 같은 날이면 그룹·날짜 유니크가 한 번만 남긴다
			GroupStreakResponse streak = activityService.groupStreakNow(groupId);
			if (streak.todayAchieved() && MILESTONES.contains(streak.current())) {
				feedRepository.insertGroupStreak(newId(), groupId, streak.current(), today);
			}
		}
	}

	// ---------- 조회·리액션 ----------

	/** 그룹 피드 최신순. 멤버만. cursor는 마지막으로 받은 feedId, limit 1~50(기본 20). */
	@Transactional(readOnly = true)
	public GroupFeedResponse feed(String userId, String groupId, String cursor, String limit) {
		String gid = requireMemberOfGroup(userId, groupId);
		int size = limit(limit);
		if (cursor != null && !ULID.matcher(cursor).matches()) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "cursor 형식이 올바르지 않습니다.");
		}
		List<FeedRow> rows = feedRepository.findPage(gid, cursor, size + 1);
		boolean hasNext = rows.size() > size;
		List<FeedRow> page = hasNext ? rows.subList(0, size) : rows;
		List<String> ids = page.stream().map(FeedRow::id).toList();
		Map<String, Map<String, Integer>> counts = feedRepository.countReactions(ids);
		Map<String, List<String>> mine = feedRepository.myReactions(ids, userId);
		List<FeedItemResponse> items = page.stream().map(row -> new FeedItemResponse(row.id(), row.type(),
			row.userId() == null ? null
				: new ActorResponse(row.userId(), row.nickname(), userService.profileImageUrlOf(row.profileImageKey())),
			row.conceptTag(), row.streak(), row.createdAt(), withZeros(counts.get(row.id())),
			mine.getOrDefault(row.id(), List.of()))).toList();
		return new GroupFeedResponse(items, hasNext ? page.get(page.size() - 1).id() : null);
	}

	/** 리액션 켜기(on=true)·끄기. 이미 그 상태면 그대로. 바뀐 뒤의 그 소식 리액션 상태를 돌려준다. */
	@Transactional
	public ReactionResponse react(String userId, String groupId, String feedId, String emoji, boolean on) {
		String gid = requireMemberOfGroup(userId, groupId);
		GroupFeedReaction reaction = reaction(emoji);
		if (feedId == null || !ULID.matcher(feedId).matches() || !feedRepository.existsInGroup(feedId, gid)) {
			throw new ApiException(ErrorCode.FORBIDDEN);
		}
		if (on) {
			feedRepository.addReaction(feedId, userId, reaction);
		} else {
			feedRepository.removeReaction(feedId, userId, reaction);
		}
		return new ReactionResponse(feedId, withZeros(feedRepository.countReactions(List.of(feedId)).get(feedId)),
			feedRepository.myReactions(List.of(feedId), userId).getOrDefault(feedId, List.of()));
	}

	private String requireMemberOfGroup(String userId, String groupId) {
		if (userRepository.findByIdAndDeletedAtIsNull(userId).isEmpty()) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
		if (groupId == null || !ULID.matcher(groupId).matches() || groupRepository.findById(groupId).isEmpty()
			|| !memberRepository.existsByGroupIdAndUserId(groupId, userId)) {
			throw new ApiException(ErrorCode.FORBIDDEN);
		}
		return groupId;
	}

	private static Map<String, Integer> withZeros(Map<String, Integer> counts) {
		Map<String, Integer> result = new LinkedHashMap<>();
		for (GroupFeedReaction r : GroupFeedReaction.values()) {
			result.put(r.name(), counts == null ? 0 : counts.getOrDefault(r.name(), 0));
		}
		return result;
	}

	private static GroupFeedReaction reaction(String raw) {
		for (GroupFeedReaction r : GroupFeedReaction.values()) {
			if (r.name().equals(raw)) {
				return r;
			}
		}
		throw new ApiException(ErrorCode.VALIDATION_ERROR, "리액션은 CLAP, FIRE, MUSCLE 중 하나입니다.");
	}

	private static int limit(String raw) {
		if (raw == null) {
			return DEFAULT_LIMIT;
		}
		try {
			int value = Integer.parseInt(raw);
			if (value >= 1 && value <= MAX_LIMIT) {
				return value;
			}
		} catch (NumberFormatException ignored) {
			// 아래에서 400
		}
		throw new ApiException(ErrorCode.VALIDATION_ERROR, "limit은 1~50 사이여야 합니다.");
	}

	private static String newId() {
		return UlidCreator.getMonotonicUlid().toString();
	}
}
