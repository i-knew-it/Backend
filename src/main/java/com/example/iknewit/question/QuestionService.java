package com.example.iknewit.question;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.question.dto.QuestionResponse;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserLevel;
import com.example.iknewit.user.UserLevelRepository;
import com.example.iknewit.user.UserRepository;
import com.github.f4b6a3.ulid.UlidCreator;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuestionService {

	// 이 기간(일) 안에 출제된 질문은 후보에서 뺀다
	private static final int RECENT_DAYS = 30;

	private final UserRepository userRepository;
	private final UserLevelRepository userLevelRepository;
	private final QuestionRepository questionRepository;
	private final DailyQuestionAssignmentRepository assignmentRepository;
	private final AnswerRepository answerRepository;

	public QuestionService(UserRepository userRepository, UserLevelRepository userLevelRepository,
		QuestionRepository questionRepository, DailyQuestionAssignmentRepository assignmentRepository,
		AnswerRepository answerRepository) {
		this.userRepository = userRepository;
		this.userLevelRepository = userLevelRepository;
		this.questionRepository = questionRepository;
		this.assignmentRepository = assignmentRepository;
		this.answerRepository = answerRepository;
	}

	/**
	 * 오늘의 질문. 사용자 타임존 기준 오늘 날짜에 이미 배정된 질문이 있으면 그대로 돌려주고, 없으면 새로 뽑아 배정한다.
	 */
	@Transactional
	public QuestionResponse getTodayQuestion(String userId) {
		User user = requireOnboardedUser(userId);
		// "오늘"은 서버(UTC) 날짜가 아니라 사용자의 타임존 기준 날짜다
		LocalDate today = LocalDate.now(ZoneId.of(user.getTimezone()));

		DailyQuestionAssignment assignment = findOrAssign(userId, today);
		Question question = questionRepository.findById(assignment.getQuestionId())
			.orElseThrow(() -> new IllegalStateException("배정된 질문이 없습니다: " + assignment.getQuestionId()));
		// 오늘(사용자 타임존 기준) 이미 답변했는지. 홈 화면이 "답변하러 가기"와 피드백 상태를 구분해서 보여주는 용도다
		Answer todayAnswer = answerRepository.findByUserIdAndAnsweredDateAndDeletedAtIsNull(userId, today).orElse(null);
		return QuestionResponse.of(question, assignment.getAssignedDate(), todayAnswer);
	}

	/**
	 * 알림용: 기준 시각의 사용자 타임존 날짜에 배정된 질문을 돌려주고, 아직 배정이 없으면 배정한다. 알림 시각에 앱을 아직 열지
	 * 않은 사용자도 오늘의 질문을 받아야 해서, 배정을 첫 조회에 맡기지 않고 여기서도 만든다(배정은 멱등이라 이후 첫 조회와
	 * 같은 질문이다). 사용자가 없거나 온보딩 전이거나 맞는 질문이 없으면 {@link ApiException}이다.
	 */
	@Transactional
	public TodayQuestion ensureTodayQuestion(String userId, Instant now) {
		User user = requireOnboardedUser(userId);
		LocalDate today = now.atZone(ZoneId.of(user.getTimezone())).toLocalDate();
		DailyQuestionAssignment assignment = findOrAssign(userId, today);
		Question question = questionRepository.findById(assignment.getQuestionId())
			.orElseThrow(() -> new IllegalStateException("배정된 질문이 없습니다: " + assignment.getQuestionId()));
		return new TodayQuestion(question.getId(), question.getContent());
	}

	private User requireOnboardedUser(String userId) {
		// Access Token은 DB를 확인하지 않으므로 그 사이 탈퇴한 계정이면 인증이 유효하지 않은 것으로 본다
		User user = userRepository.findByIdAndDeletedAtIsNull(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		if (!user.isOnboardingCompleted()) {
			throw new ApiException(ErrorCode.ONBOARDING_REQUIRED);
		}
		return user;
	}

	private DailyQuestionAssignment findOrAssign(String userId, LocalDate today) {
		return assignmentRepository.findByUserIdAndAssignedDate(userId, today)
			.orElseGet(() -> assignToday(userId, today));
	}

	private DailyQuestionAssignment assignToday(String userId, LocalDate today) {
		String questionId = pickQuestionId(userId, today);
		// 동시 요청이 먼저 넣었다면 충돌은 무시되고, 아래 조회가 먼저 들어간 배정(같은 질문)을 돌려준다
		assignmentRepository.insertIfAbsent(UlidCreator.getMonotonicUlid().toString(), userId, questionId, today);
		return assignmentRepository.findByUserIdAndAssignedDate(userId, today)
			.orElseThrow(() -> new IllegalStateException("오늘 질문 배정에 실패했습니다."));
	}

	private String pickQuestionId(String userId, LocalDate today) {
		// 사용자의 (분야, 수준) 조합 중 하나라도 맞는 질문
		List<String> matching = new ArrayList<>();
		for (UserLevel level : userLevelRepository.findByUserId(userId)) {
			matching.addAll(questionRepository.findIdsByConceptTagAndDifficulty(level.getConceptTag(), level.getLevel()));
		}
		if (matching.isEmpty()) {
			throw new ApiException(ErrorCode.NO_QUESTIONS_AVAILABLE);
		}

		Set<String> recent = assignmentRepository.findQuestionIdsAssignedSince(userId, today.minusDays(RECENT_DAYS));
		List<String> candidates = matching.stream().filter(id -> !recent.contains(id)).toList();
		if (!candidates.isEmpty()) {
			return randomOf(candidates);
		}

		// 질문이 소진됐다: 30일 제한을 풀고 가장 오래전에 출제된 질문을 고른다 (같은 날짜면 그중 랜덤)
		List<LastAssignedQuestion> lastAssigned = assignmentRepository.findLastAssignedDates(userId, matching);
		LocalDate oldest = lastAssigned.stream().map(LastAssignedQuestion::lastAssignedDate)
			.min(Comparator.naturalOrder()).orElseThrow();
		List<String> oldestQuestions = lastAssigned.stream()
			.filter(item -> item.lastAssignedDate().equals(oldest))
			.map(LastAssignedQuestion::questionId)
			.toList();
		return randomOf(oldestQuestions);
	}

	private String randomOf(List<String> ids) {
		return ids.get(ThreadLocalRandom.current().nextInt(ids.size()));
	}
}
