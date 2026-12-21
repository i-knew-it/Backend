package com.example.iknewit.history;

import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.history.HistoryQueryRepository.Position;
import com.example.iknewit.history.dto.CalendarResponse;
import com.example.iknewit.history.dto.HistoryItem;
import com.example.iknewit.history.dto.HistoryListResponse;
import com.example.iknewit.question.ConceptTags;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 학습 기록: 월별 학습 완료 캘린더와 제출한 답변 목록. 둘 다 내 데이터만 userId 조건으로 읽으므로 남의 기록은 보이지 않는다.
 * 쿼리 파라미터는 문자열로 받아 여기서 검증한다(형식 오류를 다른 API와 같은 400 VALIDATION_ERROR JSON으로 내려주기 위해).
 */
@Service
public class HistoryService {

	static final int DEFAULT_LIMIT = 20;
	static final int MAX_LIMIT = 50;

	private static final Pattern MONTH_FORMAT = Pattern.compile("\\d{4}-\\d{2}");
	private static final Pattern LIMIT_FORMAT = Pattern.compile("\\d{1,3}");
	// 답변 id(ULID)의 형식: Crockford Base32 26자(ulid-creator가 대문자로 만든다)
	private static final Pattern ULID_FORMAT = Pattern.compile("[0-9A-HJKMNP-TV-Z]{26}");

	private final UserRepository userRepository;
	private final AnswerRepository answerRepository;
	private final HistoryQueryRepository queryRepository;

	public HistoryService(UserRepository userRepository, AnswerRepository answerRepository,
		HistoryQueryRepository queryRepository) {
		this.userRepository = userRepository;
		this.answerRepository = answerRepository;
		this.queryRepository = queryRepository;
	}

	/**
	 * month("YYYY-MM")에 학습을 완료한 날과 그날의 답변 id. month가 없으면 사용자 타임존 기준 이번 달이다.
	 * 날짜는 답변일(answered_date, 제출 시점의 사용자 타임존 기준)이고, 삭제된 답변과 완료하지 않은 답변은 빠진다.
	 */
	@Transactional(readOnly = true)
	public CalendarResponse getCalendar(String userId, String month) {
		User user = requireActiveUser(userId);
		YearMonth target = month == null
			? YearMonth.now(ZoneId.of(user.getTimezone()))
			: parseMonth(month);
		return new CalendarResponse(target.toString(),
			queryRepository.findCompletedDays(userId, target.atDay(1), target.atEndOfMonth()));
	}

	/**
	 * 제출한 답변 목록(학습 완료 여부와 상관없이, 삭제된 답변 제외)을 최신순으로. conceptTag가 있으면 그 분야만.
	 * cursor는 이전 페이지의 nextCursor(마지막 항목의 answerId)이고, 한 건 더 읽어 다음 페이지가 있는지 판단한다.
	 */
	@Transactional(readOnly = true)
	public HistoryListResponse getHistory(String userId, String conceptTag, String cursor, String limit) {
		requireActiveUser(userId);
		String tag = parseConceptTag(conceptTag);
		int size = parseLimit(limit);
		Position after = cursor == null ? null : resolveCursor(userId, cursor);

		List<HistoryItem> rows = queryRepository.findPage(userId, tag, after, size + 1);
		boolean hasNext = rows.size() > size;
		List<HistoryItem> items = hasNext ? rows.subList(0, size) : rows;
		String nextCursor = hasNext ? items.get(items.size() - 1).answerId() : null;
		return new HistoryListResponse(List.copyOf(items), nextCursor);
	}

	private YearMonth parseMonth(String month) {
		if (!MONTH_FORMAT.matcher(month).matches()) {
			throw invalid("month는 YYYY-MM 형식이어야 합니다.");
		}
		try {
			return YearMonth.parse(month);
		} catch (DateTimeParseException e) {
			// 13월처럼 형식은 맞지만 없는 달
			throw invalid("month는 YYYY-MM 형식이어야 합니다.");
		}
	}

	private String parseConceptTag(String conceptTag) {
		if (conceptTag == null) {
			return null;
		}
		if (!ConceptTags.ALL.contains(conceptTag)) {
			throw invalid("지원하지 않는 분야입니다.");
		}
		return conceptTag;
	}

	private int parseLimit(String limit) {
		if (limit == null) {
			return DEFAULT_LIMIT;
		}
		if (!LIMIT_FORMAT.matcher(limit).matches()) {
			throw invalid("limit은 1에서 " + MAX_LIMIT + " 사이의 숫자여야 합니다.");
		}
		int value = Integer.parseInt(limit);
		if (value < 1 || value > MAX_LIMIT) {
			throw invalid("limit은 1에서 " + MAX_LIMIT + " 사이의 숫자여야 합니다.");
		}
		return value;
	}

	/**
	 * 커서(answerId)를 정렬 위치(답변일, id)로 바꾼다. 내 답변이면 삭제된 답변이어도 받아들인다(목록을 넘기는 사이에
	 * 그 답변이 삭제돼도 이어서 읽을 수 있게). 남의 답변이나 없는 id는 잘못된 커서로 보고 400이다.
	 * 조회 전에 ULID 형식부터 확인한다. NUL(U+0000)이 든 값은 PostgreSQL text에 넣을 수 없어 DB까지 가면 처리되지 않는
	 * 예외(500)가 되고, 형식이 틀린 값은 어차피 없는 id라 DB를 부를 필요가 없다.
	 */
	private Position resolveCursor(String userId, String cursor) {
		if (!ULID_FORMAT.matcher(cursor).matches()) {
			throw invalid("cursor가 올바르지 않습니다.");
		}
		return answerRepository.findById(cursor)
			.filter(answer -> answer.getUserId().equals(userId))
			.map(answer -> new Position(answer.getAnsweredDate(), answer.getId()))
			.orElseThrow(() -> invalid("cursor가 올바르지 않습니다."));
	}

	// Access Token은 DB를 확인하지 않으므로 그 사이 탈퇴한 계정이면 인증이 유효하지 않은 것으로 본다(다른 API와 같은 처리)
	private User requireActiveUser(String userId) {
		return userRepository.findByIdAndDeletedAtIsNull(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
	}

	private static ApiException invalid(String message) {
		return new ApiException(ErrorCode.VALIDATION_ERROR, message);
	}
}
