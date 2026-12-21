package com.example.iknewit.notification;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.notification.FcmService.SendOutcome;
import com.example.iknewit.question.QuestionService;
import com.example.iknewit.question.TodayQuestion;
import com.github.f4b6a3.ulid.UlidCreator;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 사용자 한 명에게 오늘의 질문 알림을 보내는 절차. 순서가 중요하다:
 * 1) 오늘의 질문 확보(배정이 없으면 만든다) → 2) 그날의 발송을 선점(notification_logs, 하루 1회 보장) →
 * 3) FCM 발송(트랜잭션 밖) → 4) 한 건도 확실히 못 보냈으면(보냈는지 알 수 없는 경우는 제외) 선점을 풀어 다음 주기에 다시 시도.
 * 발송 전에 선점하므로 같은 사용자에게 두 번 보내지 않는 쪽이 우선이고, 선점 뒤 서버가 죽으면 그날 알림이 사라질 수 있다.
 * 이 클래스는 트랜잭션을 열지 않는다(각 단계가 자기 트랜잭션으로 바로 커밋된다).
 */
@Service
public class NotificationDispatcher {

	private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

	static final String TITLE = "오늘의 질문이 도착했어요 ✏️";
	static final String TYPE_TODAY_QUESTION = "TODAY_QUESTION";
	// 알림 본문에 싣는 질문의 앞부분 길이(글자 수, 이모지 같은 보충 문자도 한 글자로 센다)
	static final int BODY_MAX_CODE_POINTS = 50;

	public enum Result {
		/** 한 기기 이상에 보냈다. 오늘 발송 이력이 남는다 */
		SENT,
		/** 오늘의 질문을 정할 수 없어 건너뛰었다(온보딩 전·맞는 질문 없음·탈퇴). 이력은 없다 */
		SKIPPED,
		/** 이미 오늘 발송을 선점한 처리가 있어 건너뛰었다 */
		ALREADY_CLAIMED,
		/** 한 건도 보내지 못해 선점을 풀었다. 알림 시각 구간 안에서 다음 주기에 다시 시도한다 */
		RETRY_LATER,
		/** 한 건도 확실히 보내지 못했지만 FCM이 이미 처리했을 수 있어(응답 대기 중 끊김 등) 선점을 유지했다. 다시 시도하지 않는다 */
		UNCERTAIN,
		/** 한 건도 확실히 보내지 못해 선점을 풀려 했지만 풀지 못했다. 선점이 남아 그날은 다시 시도하지 않는다(중복보다 안전한 쪽) */
		RELEASE_FAILED,
		/** FCM이 429와 함께 알려 준 재시도 가능 시각(Retry-After) 전이라 보내지 않고 건너뛰었다. 선점·이력은 없고 그 시각 뒤 주기에 다시 시도한다 */
		DEFERRED
	}

	private final QuestionService questionService;
	private final NotificationLogRepository logRepository;
	private final FcmService fcmService;
	// FCM이 429로 "이 시각 전에는 다시 보내지 말라"고 한 사용자(userId → 시각). 서버 메모리 기준이라 재시작하면 비워지고, 그
	// 경우 다음 주기에 평소처럼 다시 시도할 뿐이다(중복 발송 방지는 이 값이 아니라 notification_logs 선점이 맡는다)
	private final Map<String, Instant> retryNotBefore = new ConcurrentHashMap<>();

	public NotificationDispatcher(QuestionService questionService, NotificationLogRepository logRepository,
		FcmService fcmService) {
		this.questionService = questionService;
		this.logRepository = logRepository;
		this.fcmService = fcmService;
	}

	public Result dispatch(String userId, String timezone, Instant now) {
		// FCM이 알려 준 재시도 가능 시각 전이면 질문 확보·선점·발송 모두 하지 않는다(429를 또 맞지 않게)
		Instant notBefore = retryNotBefore.get(userId);
		if (notBefore != null) {
			if (now.isBefore(notBefore)) {
				return Result.DEFERRED;
			}
			retryNotBefore.remove(userId, notBefore);
		}

		// 발송일은 사용자 타임존 기준 날짜(알림 대상 조회와 같은 기준 시각에서 계산한다)
		LocalDate sentDate = now.atZone(ZoneId.of(timezone)).toLocalDate();

		TodayQuestion question;
		try {
			question = questionService.ensureTodayQuestion(userId, now);
		} catch (ApiException e) {
			// 질문을 정할 수 없는 사용자는 이번에는 건너뛴다. 선점하지 않으므로 다음 주기에 다시 확인한다
			log.info("오늘의 질문을 정할 수 없어 알림을 건너뜁니다: userId={}, code={}", userId, e.getErrorCode());
			return Result.SKIPPED;
		}

		if (logRepository.insertIfAbsent(UlidCreator.getMonotonicUlid().toString(), userId, sentDate, now) == 0) {
			return Result.ALREADY_CLAIMED;
		}

		SendOutcome outcome;
		try {
			outcome = fcmService.sendToUser(userId, TITLE, bodyOf(question.content()),
				Map.of("type", TYPE_TODAY_QUESTION, "questionId", question.questionId()));
		} catch (RuntimeException e) {
			// 예상 밖 실패. 선점을 풀어 다시 시도할 수 있게 하고 원래 예외는 호출한 쪽(스케줄러)이 사용자별로 격리해서 처리한다
			releaseQuietly(userId, sentDate);
			throw e;
		}

		if (outcome.successCount() == 0) {
			if (outcome.uncertainCount() > 0) {
				// 한 기기에도 확실히 보냈다고는 못 하지만, 응답을 기다리다 끊긴 것처럼 FCM이 이미 처리했을 수도 있다. 선점을
				// 풀면 다음 주기에 같은 알림이 다시 갈 수 있어서 유지한다(그날 알림이 사라질 수 있지만 중복보다 안전한 쪽)
				log.warn("알림을 보냈는지 알 수 없어 선점을 유지합니다: userId={}, date={}", userId, sentDate);
				return Result.UNCERTAIN;
			}
			// 한 기기에도 못 보냈다(FCM 일시 장애 또는 토큰이 모두 만료되어 지워짐). 확실히 보내지 못했으니 선점을 풀어 다음
			// 주기에 다시 시도한다. 토큰이 모두 지워진 경우는 알림 대상 조회가 토큰 없는 사용자를 빼므로 반복되지 않는다
			if (!releaseQuietly(userId, sentDate)) {
				return Result.RELEASE_FAILED;
			}
			rememberRetryAfter(userId, outcome.retryAfter(), now);
			return Result.RETRY_LATER;
		}
		return Result.SENT;
	}

	// 선점을 푼 뒤에만 기록한다(풀지 못했으면 선점이 남아 어차피 다시 보내지 않는다). 지난 항목은 이때 함께 지운다
	private void rememberRetryAfter(String userId, Instant retryAfter, Instant now) {
		if (retryAfter == null || !retryAfter.isAfter(now)) {
			return;
		}
		retryNotBefore.values().removeIf(until -> !until.isAfter(now));
		retryNotBefore.put(userId, retryAfter);
	}

	static String bodyOf(String questionContent) {
		String content = questionContent == null ? "" : questionContent;
		if (content.codePointCount(0, content.length()) <= BODY_MAX_CODE_POINTS) {
			return content;
		}
		return content.substring(0, content.offsetByCodePoints(0, BODY_MAX_CODE_POINTS));
	}

	// 선점을 풀다 실패해도 호출한 쪽의 흐름을 막지 않는다. 풀지 못하면 그날은 보낸 것으로 남아 다시 보내지 않는 쪽(안전한 쪽)이다
	// 풀었으면 true, 풀지 못했으면 false를 돌려준다(확정 실패 경로만 이 값으로 결과를 나눈다)
	private boolean releaseQuietly(String userId, LocalDate sentDate) {
		try {
			logRepository.release(userId, sentDate);
			return true;
		} catch (RuntimeException e) {
			log.error("알림 발송 선점을 풀지 못했습니다: userId={}, date={}, error={}", userId, sentDate,
				e.getClass().getSimpleName());
			return false;
		}
	}
}
