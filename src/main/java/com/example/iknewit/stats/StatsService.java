package com.example.iknewit.stats;

import com.example.iknewit.answer.Judgment;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.history.HistoryQueryRepository;
import com.example.iknewit.stats.dto.FieldStat;
import com.example.iknewit.stats.dto.GrassResponse;
import com.example.iknewit.stats.dto.UserStatsResponse;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserLevel;
import com.example.iknewit.user.UserLevelRepository;
import com.example.iknewit.user.UserRepository;
import com.example.iknewit.user.UserStreakRepository;
import com.example.iknewit.user.dto.StreakResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 마이페이지 학습 현황(통계·잔디). */
@Service
public class StatsService {

	// 약한 분야로 보려면 학습을 이만큼은 완료해야 한다(한두 번의 결과로 약하다고 단정하지 않게)
	static final int WEAK_FIELD_MIN_LEARNED = 3;
	static final int WEAK_FIELD_LIMIT = 3;
	// 잔디는 to를 포함한 최근 1년(365일)
	static final int GRASS_DAYS = 365;
	private static final Pattern DATE_FORMAT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

	private final UserRepository userRepository;
	private final UserStreakRepository streakRepository;
	private final UserLevelRepository levelRepository;
	private final StatsQueryRepository statsRepository;
	private final HistoryQueryRepository historyRepository;

	public StatsService(UserRepository userRepository, UserStreakRepository streakRepository,
		UserLevelRepository levelRepository, StatsQueryRepository statsRepository,
		HistoryQueryRepository historyRepository) {
		this.userRepository = userRepository;
		this.streakRepository = streakRepository;
		this.levelRepository = levelRepository;
		this.statsRepository = statsRepository;
		this.historyRepository = historyRepository;
	}

	/**
	 * 총 학습일·총 답변 수·스트릭·분야별 성취도·약한 분야. 분야는 지금 학습 설정의 분야(설정 순서)를 먼저, 설정에서 뺐지만
	 * 학습한 적 있는 분야를 뒤에(이름순) 둔다. 설정에 있지만 아직 학습하지 않은 분야는 0으로 나온다.
	 * 여러 집계 조회가 한 스냅샷을 보도록 REPEATABLE READ로 읽는다. 기본(READ COMMITTED)이면 조회 사이에 학습 완료가
	 * 커밋될 때 한 응답 안에 learnedCount 0과 accuracy 1.0처럼 서로 맞지 않는 값이 섞일 수 있다(PR #85 리뷰)
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public UserStatsResponse getStats(String userId) {
		User user = requireActiveUser(userId);
		LocalDate today = LocalDate.now(ZoneId.of(user.getTimezone()));
		StreakResponse streak = streakRepository.findByUserId(userId)
			.map(found -> StreakResponse.of(found, today))
			.orElse(StreakResponse.empty());

		Map<String, Long> learned = new HashMap<>();
		for (TagCount row : statsRepository.countCompletedByTag(userId)) {
			learned.put(row.conceptTag(), row.count());
		}
		Map<String, Map<Judgment, Long>> judgments = new HashMap<>();
		for (JudgmentCount row : statsRepository.countJudgmentsByTag(userId)) {
			judgments.computeIfAbsent(row.conceptTag(), tag -> new EnumMap<>(Judgment.class))
				.put(row.judgment(), row.count());
		}

		Set<String> tags = new LinkedHashSet<>();
		for (UserLevel level : levelRepository.findByUserIdOrderByIdAsc(userId)) {
			tags.add(level.getConceptTag());
		}
		learned.keySet().stream().filter(tag -> !tags.contains(tag)).sorted().forEach(tags::add);

		List<FieldStat> fields = new ArrayList<>();
		for (String tag : tags) {
			Map<Judgment, Long> counts = judgments.getOrDefault(tag, Map.of());
			long correct = counts.getOrDefault(Judgment.CORRECT, 0L);
			long missing = counts.getOrDefault(Judgment.MISSING, 0L);
			long wrong = counts.getOrDefault(Judgment.WRONG, 0L);
			fields.add(new FieldStat(tag, learned.getOrDefault(tag, 0L), correct, missing, wrong,
				accuracy(correct, missing, wrong)));
		}
		long totalLearnedDays = learned.values().stream().mapToLong(Long::longValue).sum();
		return new UserStatsResponse(totalLearnedDays, statsRepository.countAnswers(userId), streak,
			List.copyOf(fields), weakFields(fields));
	}

	/** 잔디: to(없으면 사용자 타임존 기준 오늘)를 포함한 최근 365일에 학습을 완료한 날. */
	@Transactional(readOnly = true)
	public GrassResponse getGrass(String userId, String to) {
		User user = requireActiveUser(userId);
		LocalDate end = to == null ? LocalDate.now(ZoneId.of(user.getTimezone())) : parseDate(to);
		LocalDate start = end.minusDays(GRASS_DAYS - 1);
		return new GrassResponse(start, end, historyRepository.findCompletedDays(userId, start, end));
	}

	static Double accuracy(long correct, long missing, long wrong) {
		long judged = correct + missing + wrong;
		if (judged == 0) {
			return null;
		}
		return BigDecimal.valueOf(correct).divide(BigDecimal.valueOf(judged), 2, RoundingMode.HALF_UP).doubleValue();
	}

	// 학습을 충분히 한 분야만, 성취도가 낮은 순(같으면 많이 학습한 순, 그다음 분야 이름순)
	private static List<String> weakFields(List<FieldStat> fields) {
		return fields.stream()
			.filter(field -> field.learnedCount() >= WEAK_FIELD_MIN_LEARNED && field.accuracy() != null)
			.sorted(Comparator.comparing(FieldStat::accuracy)
				.thenComparing(FieldStat::learnedCount, Comparator.reverseOrder())
				.thenComparing(FieldStat::conceptTag))
			.limit(WEAK_FIELD_LIMIT)
			.map(FieldStat::conceptTag)
			.toList();
	}

	private static LocalDate parseDate(String date) {
		if (!DATE_FORMAT.matcher(date).matches()) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "to는 YYYY-MM-DD 형식이어야 합니다.");
		}
		try {
			LocalDate parsed = LocalDate.parse(date);
			// DB가 다룰 수 있고 의미 있는 범위로 제한한다(형식만 맞는 먼 날짜가 쿼리로 가지 않게)
			if (parsed.getYear() < 2000 || parsed.getYear() > 9999) {
				throw new ApiException(ErrorCode.VALIDATION_ERROR, "to가 올바른 범위가 아닙니다.");
			}
			return parsed;
		} catch (DateTimeParseException e) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "to는 YYYY-MM-DD 형식이어야 합니다.");
		}
	}

	// Access Token은 DB를 확인하지 않으므로 그 사이 탈퇴한 계정이면 인증이 유효하지 않은 것으로 본다
	private User requireActiveUser(String userId) {
		return userRepository.findByIdAndDeletedAtIsNull(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
	}
}
