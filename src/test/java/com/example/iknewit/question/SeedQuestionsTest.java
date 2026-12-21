package com.example.iknewit.question;

import com.example.iknewit.common.TestNicknames;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.iknewit.common.LevelType;
import com.example.iknewit.question.dto.QuestionResponse;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserLevel;
import com.example.iknewit.user.UserLevelRepository;
import com.example.iknewit.user.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

// V5__seed_questions.sql로 적재된 질문 풀이 약속한 형태인지 검증한다. 로컬 DB와 local 프로필 필요.
// 마이그레이션이 적용된 DB를 읽기만 하며, 사용자 데이터는 트랜잭션 롤백으로 남지 않는다
@SpringBootTest
@Transactional
class SeedQuestionsTest {

	private static final int PER_LEVEL = 10;
	private static final List<String> REQUIRED_CRITERIA_KEYS = List.of("mustInclude", "shouldInclude", "commonMistakes");

	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	QuestionService questionService;
	@Autowired
	UserRepository userRepository;
	@Autowired
	UserLevelRepository userLevelRepository;

	// 시드 질문(PRESET, 지원하는 13개 분야)만 대상으로 한다. 다른 테스트가 만든 질문과 섞이지 않게 분야로 거른다
	private List<Question> seeded() {
		return questionRepository.findAll().stream()
			.filter(q -> q.getSource() == QuestionSource.PRESET && ConceptTags.ALL.contains(q.getConceptTag()))
			.toList();
	}

	@Test
	void 질문은_13분야_3수준_각_10개로_총_390개다() {
		List<Question> questions = seeded();

		assertThat(questions).hasSize(ConceptTags.ALL.size() * LevelType.values().length * PER_LEVEL).hasSize(390);
		Map<String, Long> countByTagAndLevel = questions.stream().collect(Collectors.groupingBy(
			q -> q.getConceptTag() + "/" + q.getDifficulty(), Collectors.counting()));
		assertThat(countByTagAndLevel).hasSize(ConceptTags.ALL.size() * LevelType.values().length);
		assertThat(countByTagAndLevel.values()).allMatch(count -> count == PER_LEVEL);
		assertThat(questions.stream().map(Question::getConceptTag).collect(Collectors.toSet()))
			.isEqualTo(ConceptTags.ALL);
	}

	@Test
	void ID는_26자_ULID_형식이고_중복이_없다() {
		List<String> ids = jdbcTemplate.queryForList(
			"select id from questions where source = 'PRESET' and concept_tag = any (?)", String.class,
			(Object) ConceptTags.ALL.toArray(new String[0]));

		assertThat(ids).hasSize(390);
		assertThat(ids).doesNotHaveDuplicates();
		// Crockford Base32(I, L, O, U 제외) 26자
		assertThat(ids).allMatch(id -> id.matches("[0-9A-HJKMNP-TV-Z]{26}"));
	}

	@Test
	void 질문_내용은_비어_있지_않고_서로_다르다() {
		List<String> contents = seeded().stream().map(Question::getContent).toList();

		assertThat(contents).allMatch(content -> content != null && !content.isBlank());
		assertThat(contents).doesNotHaveDuplicates();
	}

	@Test
	void 채점_기준은_세_항목을_모두_가지며_핵심_요소가_비어_있지_않다() {
		for (Question question : seeded()) {
			Map<String, Object> criteria = question.getEvaluationCriteria();
			String label = question.getConceptTag() + "/" + question.getDifficulty() + ": " + question.getContent();

			assertThat(criteria).as(label).isNotNull().containsKeys(REQUIRED_CRITERIA_KEYS.toArray(new String[0]));
			assertThat(criteria.keySet()).as(label).containsExactlyInAnyOrderElementsOf(REQUIRED_CRITERIA_KEYS);
			for (String key : REQUIRED_CRITERIA_KEYS) {
				assertThat(criteria.get(key)).as(label + " / " + key).isInstanceOf(List.class);
				List<?> items = (List<?>) criteria.get(key);
				assertThat(items).as(label + " / " + key).isNotEmpty();
				assertThat(items).as(label + " / " + key).allSatisfy(item ->
					assertThat(item).isInstanceOf(String.class).satisfies(text -> assertThat(((String) text).isBlank()).isFalse()));
			}
		}
	}

	@Test
	void 모든_분야와_수준_조합에서_오늘의_질문이_배정된다() {
		Set<String> assignedCombinations = new java.util.HashSet<>();
		for (String tag : ConceptTags.ALL) {
			for (LevelType level : LevelType.values()) {
				User user = User.builder()
					.email("seed-" + UUID.randomUUID() + "@example.com")
					.passwordHash("{bcrypt}x")
					.nickname(TestNicknames.unique("시드"))
					.provider(AuthProvider.EMAIL)
					.build();
				user.completeOnboarding(null);
				user = userRepository.saveAndFlush(user);
				userLevelRepository.saveAndFlush(UserLevel.builder().userId(user.getId()).conceptTag(tag).level(level).build());

				QuestionResponse today = questionService.getTodayQuestion(user.getId());

				// 고른 분야와 수준에 맞는 질문이 나오고, 채점 기준은 응답에 없다
				assertThat(today.conceptTag()).isEqualTo(tag);
				assertThat(today.difficulty()).isEqualTo(level);
				assignedCombinations.add(tag + "/" + level);
			}
		}
		assertThat(assignedCombinations).hasSize(39);
	}

	private Question seededByTitle(String titlePrefix) {
		return seeded().stream().filter(q -> q.getContent().startsWith(titlePrefix)).findFirst().orElseThrow();
	}

	@SuppressWarnings("unchecked")
	private List<String> criteria(Question question, String key) {
		return (List<String>) question.getEvaluationCriteria().get(key);
	}

	// V6가 UPDATE로 고친 문항이 보정된 기준을 갖는지 확인한다 (V5만 적용된 상태로 되돌아가는 일을 막는다)
	@Test
	void V6으로_보정한_문항은_보정된_채점_기준을_가진다() {
		// 정적 메서드에 인스턴스를 명시적으로 넘겨 상태에 접근하는 올바른 설명은 오답이 아니다
		Question staticMethod = seededByTitle("클래스의 인스턴스 메서드, 클래스 메서드, 정적 메서드");
		assertThat(criteria(staticMethod, "commonMistakes"))
			.containsExactly("정적 메서드는 인스턴스를 전달받지 않아도 self가 자동으로 제공된다고 설명");
		assertThat(criteria(staticMethod, "mustInclude")).hasSize(3);

		// 소유 포인터와 비소유 포인터의 복사 정책을 구분하고, 이중 해제 방지 기준은 유지한다
		Question copy = seededByTitle("복사 생성자와 대입 연산자");
		assertThat(criteria(copy, "mustInclude"))
			.noneMatch(item -> item.equals("포인터 멤버가 있으면 깊은 복사를 직접 구현"))
			.anyMatch(item -> item.contains("소유하는 raw 포인터") && item.contains("비소유 포인터"))
			.anyMatch(item -> item.contains("이중 해제"));
	}
}
