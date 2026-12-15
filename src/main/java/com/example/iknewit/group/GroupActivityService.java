package com.example.iknewit.group;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.group.dto.GroupAttendanceResponse;
import com.example.iknewit.group.dto.GroupAttendanceResponse.AttendanceMemberResponse;
import com.example.iknewit.group.dto.GroupAttendanceResponse.GroupStreakResponse;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserService;
import com.example.iknewit.user.UserStreak;
import com.example.iknewit.user.UserStreakRepository;
import com.example.iknewit.user.dto.StreakResponse;
import com.github.f4b6a3.ulid.UlidCreator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 스터디 그룹 2단계: 출석판, 그룹 스트릭, 콕 찌르기.
 * - 그룹 활동의 "하루"는 한국 시간 날짜다(멤버 타임존과 상관없이, 2026-12-15 결정). 학습 완료한 답변의 제출 시각으로 센다
 * - 그룹 스트릭: 그날까지 가입한 활동 중인 멤버의 절반 이상(올림)이 학습한 날이 며칠 연속인지. 오늘을 아직 못 채웠으면
 *   어제까지 센다(오늘은 진행 중이라 끊긴 것으로 보지 않는다). 저장하지 않고 조회할 때 계산한다
 * - 콕 찌르기: 같은 그룹의 활동 중인 다른 멤버에게, 오늘 아직 학습하지 않았을 때만, 같은 사람에게 하루 한 번(그룹이 달라도).
 *   알림은 커밋 뒤에 보내고(GroupPokeNotifier), 대상이 알림을 껐으면 보내지 않지만 찌른 사람에게는 알리지 않는다
 */
@Service
public class GroupActivityService {

	static final ZoneId GROUP_ZONE = ZoneId.of(GroupActivityQueryRepository.GROUP_ZONE);
	// 그룹 스트릭을 거슬러 세는 최대 일수
	static final int STREAK_LOOKBACK_DAYS = 365;
	private static final Pattern ULID = Pattern.compile("[0-9A-HJKMNP-TV-Z]{26}");

	private final StudyGroupRepository groupRepository;
	private final GroupMemberRepository memberRepository;
	private final GroupActivityQueryRepository activityRepository;
	private final UserRepository userRepository;
	private final UserStreakRepository streakRepository;
	private final UserService userService;
	private final ApplicationEventPublisher events;
	// 테스트가 날짜를 고정할 수 있게 바꿀 수 있다(useClock). 운영은 시스템 시각
	private Clock clock = Clock.systemUTC();

	public GroupActivityService(StudyGroupRepository groupRepository, GroupMemberRepository memberRepository,
		GroupActivityQueryRepository activityRepository, UserRepository userRepository,
		UserStreakRepository streakRepository, UserService userService, ApplicationEventPublisher events) {
		this.groupRepository = groupRepository;
		this.memberRepository = memberRepository;
		this.activityRepository = activityRepository;
		this.userRepository = userRepository;
		this.streakRepository = streakRepository;
		this.userService = userService;
		this.events = events;
	}

	/** 출석판: 멤버별 오늘 학습 여부·개인 스트릭·내가 오늘 찔렀는지와 그룹 스트릭. 멤버만 볼 수 있다. */
	// 여러 조회(학습한 날, 개인 스트릭, 찌른 기록)가 한 스냅샷을 보도록 REPEATABLE READ로 읽는다. READ COMMITTED면 조회 사이에
	// 학습 완료가 커밋될 때 learnedToday=false와 갱신된 스트릭이 한 응답에 섞인다(PR #90 리뷰, StatsService와 같은 이유)
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public GroupAttendanceResponse attendance(String userId, String groupId) {
		requireActiveUser(userId);
		StudyGroup group = findGroup(groupId);
		requireMember(group.getId(), userId);

		LocalDate today = LocalDate.now(clock.withZone(GROUP_ZONE));
		List<GroupMemberView> members = memberRepository.findActiveMemberViews(group.getId(), GroupRole.OWNER);
		List<String> memberIds = members.stream().map(GroupMemberView::userId).toList();
		Map<String, Set<LocalDate>> learned = activityRepository.learnedDates(memberIds,
			today.minusDays(STREAK_LOOKBACK_DAYS + 1));
		Map<String, UserStreak> streaks = streakRepository.findByUserIdIn(memberIds).stream()
			.collect(Collectors.toMap(UserStreak::getUserId, Function.identity()));
		Map<String, String> zones = userRepository.findAllById(memberIds).stream()
			.collect(Collectors.toMap(User::getId, User::getTimezone));
		Set<String> pokedByMe = activityRepository.pokedTargets(userId, today);

		List<AttendanceMemberResponse> board = members.stream().map(m -> {
			UserStreak streak = streaks.get(m.userId());
			int current = streak == null ? 0
				: StreakResponse.of(streak, LocalDate.now(clock.withZone(ZoneId.of(zones.get(m.userId()))))).current();
			return new AttendanceMemberResponse(m.userId(), m.nickname(), userService.profileImageUrlOf(m.profileImageKey()),
				m.role().name(), learned.getOrDefault(m.userId(), Set.of()).contains(today), current,
				!m.userId().equals(userId) && pokedByMe.contains(m.userId()));
		}).toList();
		return new GroupAttendanceResponse(group.getId(), today, groupStreak(members, learned, today), board);
	}

	/** 오늘(한국 시간). 이 서비스의 기준 시각을 따른다. */
	LocalDate today() {
		return LocalDate.now(clock.withZone(GROUP_ZONE));
	}

	/** 지금 그룹 스트릭. 호출한 쪽의 트랜잭션 안에서 읽는다(학습 완료 트랜잭션이 부르면 방금 완료한 답변도 보인다). */
	GroupStreakResponse groupStreakNow(String groupId) {
		LocalDate today = today();
		List<GroupMemberView> members = memberRepository.findActiveMemberViews(groupId, GroupRole.OWNER);
		Map<String, Set<LocalDate>> learned = activityRepository.learnedDates(
			members.stream().map(GroupMemberView::userId).toList(), today.minusDays(STREAK_LOOKBACK_DAYS + 1));
		return groupStreak(members, learned, today);
	}

	/** 그룹 스트릭 계산. 그날 가입해 있던(가입일 ≤ 그날) 멤버만 분모·분자에 넣는다. */
	static GroupStreakResponse groupStreak(List<GroupMemberView> members, Map<String, Set<LocalDate>> learned,
		LocalDate today) {
		Map<String, LocalDate> joined = members.stream().collect(Collectors.toMap(GroupMemberView::userId,
			m -> LocalDate.ofInstant(m.joinedAt(), GROUP_ZONE)));
		int todayLearned = learnedOn(joined, learned, today);
		int todayRequired = required(joined, today);
		boolean todayAchieved = achieved(joined, learned, today);

		int current = 0;
		LocalDate day = todayAchieved ? today : today.minusDays(1);
		while (current < STREAK_LOOKBACK_DAYS && achieved(joined, learned, day)) {
			current++;
			day = day.minusDays(1);
		}
		return new GroupStreakResponse(current, todayLearned, todayRequired, todayAchieved);
	}

	private static boolean achieved(Map<String, LocalDate> joined, Map<String, Set<LocalDate>> learned, LocalDate day) {
		int required = required(joined, day);
		return required > 0 && learnedOn(joined, learned, day) >= required;
	}

	// 그날 가입해 있던 멤버 수의 절반(올림). 아무도 없으면 0
	private static int required(Map<String, LocalDate> joined, LocalDate day) {
		long count = joined.values().stream().filter(d -> !d.isAfter(day)).count();
		return (int) ((count + 1) / 2);
	}

	private static int learnedOn(Map<String, LocalDate> joined, Map<String, Set<LocalDate>> learned, LocalDate day) {
		return (int) joined.entrySet().stream()
			.filter(e -> !e.getValue().isAfter(day))
			.filter(e -> learned.getOrDefault(e.getKey(), Set.of()).contains(day))
			.count();
	}

	/**
	 * 콕 찌르기. 같은 그룹의 활동 중인 다른 멤버만(자기 자신·멤버 아님 400), 오늘 이미 학습한 멤버는 409
	 * POKE_TARGET_ALREADY_LEARNED, 오늘 이미 찌른 사람은 409 ALREADY_POKED_TODAY(그룹이 달라도 같은 사람이면 한 번).
	 */
	@Transactional
	public void poke(String userId, String groupId, String targetUserId) {
		User sender = requireActiveUser(userId);
		StudyGroup group = findGroup(groupId);
		requireMember(group.getId(), userId);
		if (userId.equals(targetUserId)) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "자기 자신은 찌를 수 없습니다.");
		}
		boolean activeMember = targetUserId != null && ULID.matcher(targetUserId).matches()
			&& memberRepository.existsByGroupIdAndUserId(group.getId(), targetUserId)
			&& userRepository.findByIdAndDeletedAtIsNull(targetUserId).isPresent();
		if (!activeMember) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "그룹 멤버가 아닙니다.");
		}
		LocalDate today = LocalDate.now(clock.withZone(GROUP_ZONE));
		if (activityRepository.learnedOn(targetUserId, today)) {
			throw new ApiException(ErrorCode.POKE_TARGET_ALREADY_LEARNED);
		}
		if (!activityRepository.insertPoke(UlidCreator.getMonotonicUlid().toString(), group.getId(), userId,
			targetUserId, today)) {
			throw new ApiException(ErrorCode.ALREADY_POKED_TODAY);
		}
		events.publishEvent(new GroupPoked(group.getId(), group.getName(), sender.getNickname(), targetUserId));
	}

	/** 테스트 전용: 기준 시각을 바꾼다(자정 전후에 실행해도 fixture와 서비스의 "오늘"이 같게). */
	void useClock(Clock clock) {
		this.clock = clock;
	}

	private User requireActiveUser(String userId) {
		return userRepository.findByIdAndDeletedAtIsNull(userId).orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
	}

	private StudyGroup findGroup(String groupId) {
		if (groupId == null || !ULID.matcher(groupId).matches()) {
			throw new ApiException(ErrorCode.FORBIDDEN);
		}
		return groupRepository.findById(groupId).orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
	}

	private void requireMember(String groupId, String userId) {
		if (!memberRepository.existsByGroupIdAndUserId(groupId, userId)) {
			throw new ApiException(ErrorCode.FORBIDDEN);
		}
	}
}
