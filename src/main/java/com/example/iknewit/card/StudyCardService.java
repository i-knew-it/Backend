package com.example.iknewit.card;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerFeedbackItem;
import com.example.iknewit.answer.AnswerFeedbackItemRepository;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.answer.Judgment;
import com.example.iknewit.card.CardQueryRepository.Position;
import com.example.iknewit.card.dto.CardFeedback;
import com.example.iknewit.card.dto.CardListResponse;
import com.example.iknewit.card.dto.CardResponse;
import com.example.iknewit.card.dto.CardStatusRequest;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.question.ConceptTags;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.user.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 스터디 카드. 학습을 완료한 오늘의 질문은 맞든 틀리든 카드가 된다(사용자 + 질문당 1장, 자유 채팅은 포함하지 않음).
 * 카드 문구는 저장하지 않고 질문·채점 기준·마지막 답변의 피드백으로 조회할 때 조합한다(AI 호출 없음).
 * 학습을 완료한 답변은 수정할 수 없어서 조합에 쓰는 데이터는 완료 뒤 바뀌지 않는다.
 */
@Service
public class StudyCardService {

	private static final int DEFAULT_LIMIT = 20;
	private static final int MAX_LIMIT = 50;
	private static final Pattern LIMIT_FORMAT = Pattern.compile("\\d{1,3}");
	// 카드 id(ULID)의 형식: Crockford Base32 26자
	private static final Pattern ULID_FORMAT = Pattern.compile("[0-9A-HJKMNP-TV-Z]{26}");

	private final UserRepository userRepository;
	private final StudyCardRepository cardRepository;
	private final CardQueryRepository queryRepository;
	private final QuestionRepository questionRepository;
	private final AnswerRepository answerRepository;
	private final AnswerFeedbackItemRepository feedbackItemRepository;

	public StudyCardService(UserRepository userRepository, StudyCardRepository cardRepository,
		CardQueryRepository queryRepository, QuestionRepository questionRepository,
		AnswerRepository answerRepository, AnswerFeedbackItemRepository feedbackItemRepository) {
		this.userRepository = userRepository;
		this.cardRepository = cardRepository;
		this.queryRepository = queryRepository;
		this.questionRepository = questionRepository;
		this.answerRepository = answerRepository;
		this.feedbackItemRepository = feedbackItemRepository;
	}

	/**
	 * 학습을 처음 완료한 답변으로 카드를 만들거나(그 질문의 카드가 없으면) 최신 답변으로 갱신한다.
	 * 학습 완료 트랜잭션 안에서, 사용자 행을 잠근 상태로 불린다(같은 사용자의 카드 생성이 겹치지 않음).
	 */
	@Transactional
	public void recordLearning(String userId, Answer answer, Instant studiedAt) {
		boolean hasMistakes = feedbackItemRepository.findByAnswerIdOrderByIdAsc(answer.getId()).stream()
			.anyMatch(item -> isMistake(item.getJudgment()));
		cardRepository.findByUserIdAndQuestionId(userId, answer.getQuestionId())
			.ifPresentOrElse(
				card -> card.relearn(answer.getId(), studiedAt, hasMistakes),
				() -> {
					Question question = questionRepository.findById(answer.getQuestionId()).orElseThrow();
					// 완료 트랜잭션 안에서 바로 반영해서 제약 위반이 커밋 시점이 아니라 이 자리에서 드러나게 한다
					cardRepository.saveAndFlush(StudyCard.builder()
						.userId(userId)
						.questionId(question.getId())
						.answerId(answer.getId())
						.conceptTag(question.getConceptTag())
						.studiedAt(studiedAt)
						.hasMistakes(hasMistakes)
						.build());
				});
	}

	/**
	 * 내 카드 목록. 다시 보기 → 빠뜨림·오류가 있던 카드 → 다 맞은 카드 → 이해했어요 순, 같은 묶음은 최근 학습 순.
	 * cursor는 이전 페이지의 nextCursor(마지막 카드의 정렬 위치를 담은 불투명 문자열)이고, 한 건 더 읽어 다음 페이지가 있는지 판단한다.
	 */
	@Transactional(readOnly = true)
	public CardListResponse getCards(String userId, String conceptTag, String cursor, String limit) {
		requireActiveUser(userId);
		String tag = parseConceptTag(conceptTag);
		int size = parseLimit(limit);
		Position after = cursor == null ? null : CardCursor.decode(cursor)
			.orElseThrow(() -> invalid("cursor가 올바르지 않습니다."));

		List<StudyCard> rows = queryRepository.findPage(userId, tag, after, size + 1);
		boolean hasNext = rows.size() > size;
		List<StudyCard> cards = hasNext ? rows.subList(0, size) : rows;
		// 커서에는 카드 id가 아니라 발급 시점의 정렬 위치를 담는다. 카드 id만 담으면 다음 페이지를 읽기 전에 그 카드의
		// 상태를 바꿨을 때(예: 이해했어요) 위치를 다시 계산해 아직 보지 않은 카드를 건너뛴다(PR #83 리뷰)
		String nextCursor = hasNext ? CardCursor.encode(positionOf(cards.get(cards.size() - 1))) : null;
		return new CardListResponse(toResponses(cards), nextCursor);
	}

	/** 카드에 "다시 보기"/"이해했어요"를 표시하거나 해제한다. 남의·없는 카드는 403. */
	@Transactional
	public CardResponse changeStatus(String userId, String cardId, CardStatusRequest request) {
		ReviewStatus status = parseStatus(request == null ? null : request.status());
		// 사용자 행을 잠가 같은 사용자의 학습 완료(카드 재학습)와 겹치지 않게 한다. 잠금을 얻은 뒤 카드를 읽으므로
		// 그사이 커밋된 재학습 결과를 보고, 재학습도 이 변경이 커밋된 뒤의 카드를 읽는다(CLAUDE.md 개발 주의사항 8)
		if (userRepository.findByIdForUpdate(userId).isEmpty()) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
		StudyCard card = findOwnCard(userId, cardId);
		card.changeStatus(status);
		return toResponses(List.of(card)).get(0);
	}

	private StudyCard findOwnCard(String userId, String cardId) {
		// 형식이 틀린 id(NUL 포함)는 DB에 보내지 않는다. 없는 카드와 같은 403으로 답한다
		if (cardId == null || !ULID_FORMAT.matcher(cardId).matches()) {
			throw new ApiException(ErrorCode.FORBIDDEN);
		}
		return cardRepository.findById(cardId)
			.filter(card -> card.getUserId().equals(userId))
			.orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
	}

	// 카드 문구 조합: 질문·답변·피드백을 카드 수와 상관없이 각각 한 번에 읽는다
	private List<CardResponse> toResponses(List<StudyCard> cards) {
		if (cards.isEmpty()) {
			return List.of();
		}
		Map<String, Question> questions = byId(questionRepository.findAllById(
			cards.stream().map(StudyCard::getQuestionId).distinct().toList()), Question::getId);
		List<String> answerIds = cards.stream().map(StudyCard::getAnswerId).distinct().toList();
		Map<String, Answer> answers = byId(answerRepository.findAllById(answerIds), Answer::getId);
		Map<String, List<AnswerFeedbackItem>> feedback = feedbackItemRepository.findByAnswerIdInOrderByIdAsc(answerIds)
			.stream()
			.collect(Collectors.groupingBy(item -> item.getAnswer().getId()));

		List<CardResponse> responses = new ArrayList<>(cards.size());
		for (StudyCard card : cards) {
			Question question = questions.get(card.getQuestionId());
			Answer answer = answers.get(card.getAnswerId());
			List<AnswerFeedbackItem> items = feedback.getOrDefault(card.getAnswerId(), List.of());
			responses.add(new CardResponse(card.getId(), card.getQuestionId(), card.getAnswerId(),
				card.getConceptTag(), question.getDifficulty(), question.getContent(), answer.getAnsweredDate(),
				card.getReviewStatus(), card.getLastErrorAt() != null, card.getLastStudiedAt(),
				keyPoints(question), feedbackOf(items, Judgment.CORRECT), mistakesOf(items)));
		}
		return responses;
	}

	private static List<String> keyPoints(Question question) {
		Map<String, Object> criteria = question.getEvaluationCriteria();
		if (criteria == null || !(criteria.get("mustInclude") instanceof Collection<?> points)) {
			return List.of();
		}
		return points.stream().map(String::valueOf).toList();
	}

	private static List<CardFeedback> feedbackOf(List<AnswerFeedbackItem> items, Judgment judgment) {
		return items.stream().filter(item -> item.getJudgment() == judgment).map(StudyCardService::toFeedback).toList();
	}

	// 빠뜨림·오류. 판단 보류(UNCERTAIN)는 오답으로 보지 않아 카드에 싣지 않는다
	private static List<CardFeedback> mistakesOf(List<AnswerFeedbackItem> items) {
		return items.stream().filter(item -> isMistake(item.getJudgment())).map(StudyCardService::toFeedback).toList();
	}

	private static CardFeedback toFeedback(AnswerFeedbackItem item) {
		return new CardFeedback(item.getJudgment(), item.getTargetText(), item.getReason());
	}

	private static boolean isMistake(Judgment judgment) {
		return judgment == Judgment.MISSING || judgment == Judgment.WRONG;
	}

	private static <T> Map<String, T> byId(List<T> rows, Function<T, String> id) {
		return rows.stream().collect(Collectors.toMap(id, Function.identity()));
	}

	private static Position positionOf(StudyCard card) {
		return new Position(CardQueryRepository.rank(card), card.getLastStudiedAt(), card.getId());
	}

	private static ReviewStatus parseStatus(String status) {
		if (status == null) {
			throw invalid("status는 REVIEW_AGAIN, UNDERSTOOD, DEFAULT 중 하나여야 합니다.");
		}
		return switch (status) {
			case "REVIEW_AGAIN" -> ReviewStatus.REVIEW_AGAIN;
			case "UNDERSTOOD" -> ReviewStatus.UNDERSTOOD;
			case "DEFAULT" -> ReviewStatus.DEFAULT;
			default -> throw invalid("status는 REVIEW_AGAIN, UNDERSTOOD, DEFAULT 중 하나여야 합니다.");
		};
	}

	private static String parseConceptTag(String conceptTag) {
		if (conceptTag == null) {
			return null;
		}
		if (!ConceptTags.ALL.contains(conceptTag)) {
			throw invalid("지원하지 않는 분야입니다.");
		}
		return conceptTag;
	}

	private static int parseLimit(String limit) {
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

	// Access Token은 DB를 확인하지 않으므로 그 사이 탈퇴한 계정이면 인증이 유효하지 않은 것으로 본다
	private void requireActiveUser(String userId) {
		if (userRepository.findByIdAndDeletedAtIsNull(userId).isEmpty()) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
	}

	private static ApiException invalid(String message) {
		return new ApiException(ErrorCode.VALIDATION_ERROR, message);
	}
}
