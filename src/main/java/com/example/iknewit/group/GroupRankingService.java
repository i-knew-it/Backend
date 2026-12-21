package com.example.iknewit.group;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.group.GroupRankingRepository.GroupScore;
import com.example.iknewit.group.GroupRankingRepository.RankedGroup;
import com.example.iknewit.group.dto.GroupRankingResponse;
import com.example.iknewit.group.dto.GroupRankingResponse.MyGroupRankingResponse;
import com.example.iknewit.group.dto.GroupRankingResponse.RankingItemResponse;
import com.example.iknewit.user.UserRepository;
import com.github.f4b6a3.ulid.UlidCreator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 스터디 그룹 4단계: 그룹 간 주간 순위(2026-12-15 결정).
 * - 한 주는 월요일 00:00 ~ 일요일 24:00(한국 시간). 기준은 주간 참여율 = 학습한 칸 / 전체 칸이고, 칸은 멤버마다
 *   가입한 날(또는 주 시작)부터 기준일까지의 날이다(주 중간에 들어온 멤버가 점수를 깎지 않게)
 * - 활동 중인 멤버 3명 이상이고 순위 참여를 켠 그룹만 순위에 든다(공개·비공개 모두). 참여율이 같으면 공동 순위(1·2·2·4)
 * - 이번 주는 조회할 때 계산한다. 지난주는 매일 01:00 스케줄러가 아직 확정하지 않았으면 확정해 저장하고, 10위 안의 그룹에
 *   피드 소식(WEEKLY_RANK)을 남긴다. 확정 전에 지난주를 조회하면 같은 방식으로 계산해 finalized=false로 준다
 */
@Service
public class GroupRankingService {

	static final int MIN_MEMBERS = 3;
	static final int TOP_LIMIT = 50;
	// 이 순위 안이면 확정할 때 그룹 피드에 소식을 남긴다
	static final int FEED_RANK_LIMIT = 10;

	private final GroupRankingRepository rankingRepository;
	private final GroupMemberRepository memberRepository;
	private final GroupFeedRepository feedRepository;
	private final UserRepository userRepository;
	// 테스트가 날짜를 고정할 수 있게 바꿀 수 있다(useClock). 운영은 시스템 시각
	private Clock clock = Clock.systemUTC();

	public GroupRankingService(GroupRankingRepository rankingRepository, GroupMemberRepository memberRepository,
		GroupFeedRepository feedRepository, UserRepository userRepository) {
		this.rankingRepository = rankingRepository;
		this.memberRepository = memberRepository;
		this.feedRepository = feedRepository;
		this.userRepository = userRepository;
	}

	/** week: current(기본)·last. 순위 상위 50개와 내 그룹의 순위. */
	// 순위와 내 그룹 목록을 한 스냅샷에서 읽는다(사이에 가입·나가기가 커밋돼도 joined와 myGroups가 어긋나지 않게)
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public GroupRankingResponse rankings(String userId, String week) {
		userRepository.findByIdAndDeletedAtIsNull(userId).orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		boolean last = parseWeek(week);
		// 기준 날짜는 한 번만 읽는다. 따로 읽으면 일요일 자정을 사이에 두고 weekEnd=일요일, asOf=다음 월요일이 되어
		// 이번 주에 8일을 넣는다(PR #92 리뷰)
		LocalDate today = today();
		LocalDate thisWeek = weekStartOf(today);
		LocalDate weekStart = last ? thisWeek.minusWeeks(1) : thisWeek;
		LocalDate weekEnd = weekStart.plusDays(6);
		LocalDate asOf = last ? weekEnd : today;

		boolean finalized = last && rankingRepository.isFinalized(weekStart);
		List<RankedGroup> groups = finalized ? sorted(rankingRepository.findWeek(weekStart))
			: rank(rankingRepository.scores(weekStart, asOf));

		List<MyGroupView> mine = memberRepository.findMyGroups(userId);
		Set<String> myIds = mine.stream().map(v -> v.group().getId()).collect(Collectors.toSet());
		List<RankingItemResponse> items = groups.stream()
			.filter(g -> g.status() == GroupRankingStatus.RANKED)
			.limit(TOP_LIMIT)
			.map(g -> item(g, myIds.contains(g.groupId())))
			.toList();
		Map<String, RankedGroup> byId = groups.stream().collect(Collectors.toMap(RankedGroup::groupId, Function.identity()));
		List<MyGroupRankingResponse> myGroups = mine.stream().map(v -> {
			RankedGroup g = byId.get(v.group().getId());
			if (g == null) {
				return new MyGroupRankingResponse(v.group().getId(), v.group().getName(), GroupRankingStatus.NO_RECORD.name(),
					null, null, null, null, null);
			}
			return new MyGroupRankingResponse(g.groupId(), v.group().getName(), g.status().name(), g.rank(),
				g.memberCount(), rate(g), g.learnedSlots(), g.totalSlots());
		}).toList();
		return new GroupRankingResponse(last ? "LAST" : "CURRENT", weekStart, weekEnd, asOf, finalized, items, myGroups);
	}

	/** 지난주(오늘 기준) 순위를 아직 확정하지 않았으면 확정한다. 저장한 그룹 수, 이미 확정했으면 비어 있다. */
	@Transactional
	public OptionalInt finalizeLastWeek() {
		return finalizeWeek(weekStartOf(today()).minusWeeks(1));
	}

	/**
	 * 그 주의 순위를 일요일까지 집계해 저장하고, 10위 안의 그룹 피드에 소식을 남긴다. 저장한 그룹 수(그룹이 없던 주도 확정은 되고 0).
	 * 주마다 하나인 확정 표식을 먼저 넣어 선점하고, 이미 확정했거나 다른 실행이 확정했으면 아무것도 하지 않고 비어 있다.
	 * 결과 행·소식도 ON CONFLICT DO NOTHING이고 소식은 실제로 저장한 행에만 남긴다.
	 */
	@Transactional
	public OptionalInt finalizeWeek(LocalDate weekStart) {
		if (!rankingRepository.claimRun(weekStart)) {
			return OptionalInt.empty();
		}
		// 집계보다 먼저 그룹 행을 잠근다. 잠그지 않으면 집계와 저장 사이에 커밋된 순위 참여 끄기를 놓치고, 그룹이 지워지면
		// 외래키 오류로 그 주의 확정 전체가 롤백된다(PR #92 2차 리뷰, GroupConcurrencyTest로 재현). READ COMMITTED라
		// 잠금을 얻은 뒤의 집계는 기다린 변경을 본다
		rankingRepository.lockAllGroups();
		LocalDate feedDate = weekStart.plusWeeks(1);
		int saved = 0;
		for (RankedGroup group : rank(rankingRepository.scores(weekStart, weekStart.plusDays(6)))) {
			if (!rankingRepository.insert(weekStart, group)) {
				continue;
			}
			saved++;
			if (group.status() == GroupRankingStatus.RANKED && group.rank() <= FEED_RANK_LIMIT) {
				feedRepository.insertWeeklyRank(UlidCreator.getMonotonicUlid().toString(), group.groupId(), group.rank(),
					feedDate);
			}
		}
		rankingRepository.completeRun(weekStart, saved);
		return OptionalInt.of(saved);
	}

	/**
	 * 집계에 상태와 순위를 붙인다. 순위 참여를 끈 그룹은 RANKING_DISABLED, 멤버 3명 미만은 NOT_ENOUGH_MEMBERS.
	 * 나머지는 참여율 내림차순으로 순위를 매기고(분수로 정확히 비교, 같으면 공동 순위), 같은 참여율 안에서는 학습한 칸이 많은 그룹,
	 * 그다음 groupId 순으로 늘어놓는다. 순위에 든 그룹이 먼저, 빠진 그룹은 뒤에 온다.
	 */
	static List<RankedGroup> rank(List<GroupScore> scores) {
		List<GroupScore> eligible = scores.stream()
			.filter(s -> s.rankingEnabled() && s.memberCount() >= MIN_MEMBERS)
			.sorted(((Comparator<GroupScore>) GroupRankingService::compareRate)
				.thenComparing(GroupScore::learnedSlots, Comparator.reverseOrder())
				.thenComparing(GroupScore::groupId))
			.toList();
		List<RankedGroup> result = new ArrayList<>();
		int rank = 0;
		for (int i = 0; i < eligible.size(); i++) {
			GroupScore s = eligible.get(i);
			if (i == 0 || compareRate(eligible.get(i - 1), s) != 0) {
				rank = i + 1;
			}
			result.add(ranked(s, GroupRankingStatus.RANKED, rank));
		}
		for (GroupScore s : scores) {
			if (!s.rankingEnabled()) {
				result.add(ranked(s, GroupRankingStatus.RANKING_DISABLED, null));
			} else if (s.memberCount() < MIN_MEMBERS) {
				result.add(ranked(s, GroupRankingStatus.NOT_ENOUGH_MEMBERS, null));
			}
		}
		return result;
	}

	// 참여율 내림차순 비교(a가 높으면 음수). learned/total을 곱셈으로 비교해 반올림 오차 없이 공동 순위를 가린다
	private static int compareRate(GroupScore a, GroupScore b) {
		return Long.compare((long) b.learnedSlots() * a.totalSlots(), (long) a.learnedSlots() * b.totalSlots());
	}

	private static RankedGroup ranked(GroupScore s, GroupRankingStatus status, Integer rank) {
		return new RankedGroup(s.groupId(), s.name(), s.visibility(), status, rank, s.memberCount(), s.learnedSlots(),
			s.totalSlots());
	}

	// 저장된 결과를 계산 결과와 같은 순서로: 순위에 든 그룹(순위, 학습한 칸 많은 순, groupId), 그다음 빠진 그룹
	private static List<RankedGroup> sorted(List<RankedGroup> stored) {
		return stored.stream()
			.sorted(Comparator.comparing((RankedGroup g) -> g.rank() == null ? Integer.MAX_VALUE : g.rank())
				.thenComparing(RankedGroup::learnedSlots, Comparator.reverseOrder())
				.thenComparing(RankedGroup::groupId))
			.toList();
	}

	// 멤버가 아닌 비공개 그룹은 이름·인원·참여율까지만 보여 주고 칸 수는 숨긴다(2026-12-15 결정, PR #92 2차 리뷰)
	private static RankingItemResponse item(RankedGroup g, boolean joined) {
		boolean showSlots = joined || !GroupVisibility.PRIVATE.name().equals(g.visibility());
		return new RankingItemResponse(g.rank(), g.groupId(), g.name(), g.visibility(), g.memberCount(), rate(g),
			showSlots ? g.learnedSlots() : null, showSlots ? g.totalSlots() : null, joined);
	}

	private static double rate(RankedGroup g) {
		if (g.totalSlots() == 0) {
			return 0;
		}
		return BigDecimal.valueOf(g.learnedSlots())
			.divide(BigDecimal.valueOf(g.totalSlots()), 2, RoundingMode.HALF_UP).doubleValue();
	}

	private static boolean parseWeek(String week) {
		if (week == null || week.equals("current")) {
			return false;
		}
		if (week.equals("last")) {
			return true;
		}
		throw new ApiException(ErrorCode.VALIDATION_ERROR, "week는 current 또는 last입니다.");
	}

	static LocalDate weekStartOf(LocalDate date) {
		return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
	}

	/** 오늘(한국 시간). */
	LocalDate today() {
		return LocalDate.now(clock.withZone(GroupActivityService.GROUP_ZONE));
	}

	void useClock(Clock clock) {
		this.clock = clock;
	}
}
