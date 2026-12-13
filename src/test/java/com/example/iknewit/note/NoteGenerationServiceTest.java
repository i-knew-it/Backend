package com.example.iknewit.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.iknewit.ai.AiFeedbackException;
import com.example.iknewit.ai.AiNoteService;
import com.example.iknewit.ai.NoteResult;
import com.example.iknewit.ai.TokenUsage;
import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerFeedbackItem;
import com.example.iknewit.answer.AnswerFeedbackItemRepository;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.answer.ChatMessage;
import com.example.iknewit.answer.ChatMessageRepository;
import com.example.iknewit.answer.ChatRole;
import com.example.iknewit.answer.Judgment;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 노트 생성(NoteGenerationService, NoteGenerator)의 결과 기록을 검증한다. AI는 가짜(AiNoteService)로 대체한다.
 * 노트 생성은 DB 트랜잭션 밖에서 AI를 부르고 별도 트랜잭션으로 저장하므로 @Transactional을 쓰지 않고(데이터를 커밋해 두고),
 * 테스트가 끝나면 직접 지운다. 로컬 DB와 local 프로필 필요.
 */
@SpringBootTest
class NoteGenerationServiceTest {

	private static final String ANSWER_CONTENT = "프로세스는 독립된 메모리 공간을 가진다";
	private static final String NOTE_CONTENT = "## 프로세스와 스레드\n날짜: 2026-12-03 | 분야: OS | 수준: BEGINNER";

	@Autowired
	NoteGenerationService service;
	@Autowired
	NoteGenerator generator;
	@Autowired
	LearningNoteRepository noteRepository;
	@Autowired
	UserRepository userRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	AnswerFeedbackItemRepository itemRepository;
	@Autowired
	ChatMessageRepository chatMessageRepository;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	PlatformTransactionManager transactionManager;
	@MockitoBean
	AiNoteService aiNoteService;

	private final String tag = "NG-" + UUID.randomUUID().toString().substring(0, 8);
	private final List<String> userIds = new ArrayList<>();
	private int dayOffset = 0;

	@AfterEach
	void cleanUp() {
		for (String userId : userIds) {
			String answers = "(select id from answers where user_id = ?)";
			jdbcTemplate.update("delete from learning_notes where answer_id in " + answers, userId);
			jdbcTemplate.update("delete from ai_usage_logs where answer_id in " + answers, userId);
			jdbcTemplate.update("delete from chat_messages where answer_id in " + answers, userId);
			jdbcTemplate.update("delete from answer_feedback_items where answer_id in " + answers, userId);
			// 학습을 완료하면 스터디 카드가 생기고 카드가 answers를 참조하므로 먼저 지운다
			jdbcTemplate.update("delete from study_cards where user_id = ?", userId);
			jdbcTemplate.update("delete from answers where user_id = ?", userId);
			jdbcTemplate.update("delete from users where id = ?", userId);
		}
		jdbcTemplate.update("delete from questions where concept_tag = ?", tag);
		userIds.clear();
	}

	// ---------- 준비 ----------

	private record Fixture(User user, Answer answer) {
	}

	// 학습을 완료한 답변과 피드백 항목, PENDING 노트를 커밋해 둔다
	private Fixture fixture() {
		User user = userRepository.saveAndFlush(User.builder()
			.email("ng-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("노트생성")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
		userIds.add(user.getId());
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("프로세스와 스레드의 차이는?").evaluationCriteria(Map.of()).build());
		Answer answer = answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content(ANSWER_CONTENT)
			.answeredDate(LocalDate.now().minusDays(dayOffset++)).build());
		jdbcTemplate.update("update answers set feedback_status = 'COMPLETED'::feedback_status, "
			+ "status = 'COMPLETED'::answer_status where id = ?", answer.getId());
		item(answer, Judgment.CORRECT, "독립된 메모리 공간", "관계를 정확히 설명했습니다.");
		item(answer, Judgment.MISSING, null, "컨텍스트 스위칭 설명이 없습니다.");
		item(answer, Judgment.WRONG, "스레드는 느리다", "스레드가 더 가볍습니다.");
		item(answer, Judgment.UNCERTAIN, null, "판단을 보류한 항목입니다.");
		noteRepository.saveAndFlush(LearningNote.builder().answerId(answer.getId()).userId(user.getId()).build());
		return new Fixture(user, answer);
	}

	private void item(Answer answer, Judgment judgment, String target, String reason) {
		itemRepository.saveAndFlush(AnswerFeedbackItem.builder().answer(answerRepository.getReferenceById(answer.getId()))
			.judgment(judgment).targetText(target).reason(reason).build());
	}

	// 학습 완료 전에 나눈 대화(노트 행 생성 시각보다 1시간 앞)를 저장한다. 노트는 이 대화만 입력으로 쓴다
	private void chat(Answer answer, ChatRole role, String content) {
		saveChat(answer, role, content, "- interval '1 hour'");
	}

	// 학습 완료 뒤에 나눈 대화(노트 행 생성 시각보다 1시간 뒤)를 저장한다. 노트 입력에서 빠져야 한다
	private void chatAfterCompletion(Answer answer, ChatRole role, String content) {
		saveChat(answer, role, content, "+ interval '1 hour'");
	}

	private void saveChat(Answer answer, ChatRole role, String content, String shift) {
		ChatMessage saved = chatMessageRepository.saveAndFlush(ChatMessage.builder()
			.answer(answerRepository.getReferenceById(answer.getId())).role(role).content(content).build());
		// 저장 시각은 감사 기능이 정하므로, 노트 행 생성 시각(= 학습 완료 시각)을 기준으로 직접 맞춘다
		jdbcTemplate.update("update chat_messages set created_at = (select created_at from learning_notes where answer_id = ?) "
			+ shift + " where id = ?", answer.getId(), saved.getId());
	}

	private String statusOf(Answer answer) {
		return jdbcTemplate.queryForObject("select status::text from learning_notes where answer_id = ?", String.class,
			answer.getId());
	}

	private String contentOf(Answer answer) {
		return jdbcTemplate.queryForObject("select content from learning_notes where answer_id = ?", String.class,
			answer.getId());
	}

	private List<Map<String, Object>> usageLogs(Answer answer) {
		return jdbcTemplate.queryForList("select feature::text as feature, prompt_tokens, completion_tokens, "
			+ "estimated_cost_usd from ai_usage_logs where answer_id = ?", answer.getId());
	}

	// ---------- 성공 ----------

	@Test
	void 생성에_성공하면_내용을_저장하고_COMPLETED가_된다() {
		Fixture f = fixture();
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, new TokenUsage(900, 600)));

		service.generateNote(f.answer().getId());

		assertThat(statusOf(f.answer())).isEqualTo("COMPLETED");
		assertThat(contentOf(f.answer())).isEqualTo(NOTE_CONTENT);
	}

	@Test
	void 성공하면_NOTE로_토큰_사용량과_단가를_적용한_비용을_기록한다() {
		Fixture f = fixture();
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, new TokenUsage(900, 600)));

		service.generateNote(f.answer().getId());

		assertThat(usageLogs(f.answer())).hasSize(1);
		Map<String, Object> usage = usageLogs(f.answer()).get(0);
		assertThat(usage).containsEntry("feature", "NOTE").containsEntry("prompt_tokens", 900)
			.containsEntry("completion_tokens", 600);
		// 설정 단가(입력 0.10, 출력 0.50 / 1M 토큰): (900 × 0.10 + 600 × 0.50) / 1M = 0.00039
		assertThat((java.math.BigDecimal) usage.get("estimated_cost_usd")).isEqualByComparingTo("0.000390");
	}

	@Test
	void 응답에_토큰_정보가_없으면_사용량_로그는_남기지_않는다() {
		Fixture f = fixture();
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, null));

		service.generateNote(f.answer().getId());

		assertThat(statusOf(f.answer())).isEqualTo("COMPLETED");
		assertThat(usageLogs(f.answer())).isEmpty();
	}

	// ---------- 프롬프트 ----------

	@Test
	void AI에는_질문_답변_피드백_채팅만_넘기고_이름과_이메일은_넘기지_않는다() {
		Fixture f = fixture();
		chat(f.answer(), ChatRole.USER, "스레드 스위칭이 왜 더 빠른가요?");
		chat(f.answer(), ChatRole.ASSISTANT, "메모리 공간을 공유하기 때문입니다.");
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, null));

		service.generateNote(f.answer().getId());

		ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
		ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
		verify(aiNoteService).generate(system.capture(), user.capture());
		assertThat(user.getValue()).contains("프로세스와 스레드의 차이는?")
			.contains("<answer>\n" + ANSWER_CONTENT + "\n</answer>")
			.contains("맞게 설명: 관계를 정확히 설명했습니다.")
			.contains("빠뜨림: 컨텍스트 스위칭 설명이 없습니다.")
			.contains("개념 오류: 스레드가 더 가볍습니다.")
			// 판단 보류 항목은 노트에 넣지 않는다
			.doesNotContain("판단을 보류한 항목입니다.")
			.contains("사용자: <chat_message>스레드 스위칭이 왜 더 빠른가요?</chat_message>")
			.contains("AI: 메모리 공간을 공유하기 때문입니다.")
			.contains("### 채팅에서 정리한 내용")
			.contains("분야: " + tag + " | 수준: BEGINNER");
		assertThat(user.getValue()).doesNotContain(f.user().getEmail()).doesNotContain(f.user().getNickname());
		assertThat(system.getValue()).doesNotContain(f.user().getEmail()).doesNotContain(f.user().getNickname());
	}

	@Test
	void 학습_완료_뒤에_나눈_대화는_노트_입력에_넣지_않는다() {
		Fixture f = fixture();
		chat(f.answer(), ChatRole.USER, "완료 전 질문");
		chat(f.answer(), ChatRole.ASSISTANT, "완료 전 답");
		chatAfterCompletion(f.answer(), ChatRole.USER, "완료 뒤 질문");
		chatAfterCompletion(f.answer(), ChatRole.ASSISTANT, "완료 뒤 답");
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, null));

		service.generateNote(f.answer().getId());

		ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
		verify(aiNoteService).generate(anyString(), user.capture());
		assertThat(user.getValue()).contains("완료 전 질문", "완료 전 답")
			.doesNotContain("완료 뒤 질문").doesNotContain("완료 뒤 답");
		// 대화는 지워지지 않고 그대로 남아 있다(노트 입력에서만 빠진다)
		assertThat(chatMessageRepository.findByAnswerIdOrderByIdAsc(f.answer().getId())).hasSize(4);
	}

	@Test
	void 완료_뒤의_대화만_있으면_채팅_대화_블록과_채팅_섹션을_뺀다() {
		Fixture f = fixture();
		chatAfterCompletion(f.answer(), ChatRole.USER, "완료 뒤 질문");
		chatAfterCompletion(f.answer(), ChatRole.ASSISTANT, "완료 뒤 답");
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, null));

		service.generateNote(f.answer().getId());

		ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
		verify(aiNoteService).generate(anyString(), user.capture());
		assertThat(user.getValue()).doesNotContain("[채팅 대화]").doesNotContain("채팅에서 정리한 내용").doesNotContain("완료 뒤");
	}

	@Test
	void 재생성해도_처음_생성과_같은_입력을_쓰고_완료_뒤의_대화는_섞이지_않는다() {
		Fixture f = fixture();
		chat(f.answer(), ChatRole.USER, "완료 전 질문");
		chat(f.answer(), ChatRole.ASSISTANT, "완료 전 답");
		when(aiNoteService.generate(anyString(), anyString()))
			.thenThrow(new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException(), null))
			.thenReturn(new NoteResult(NOTE_CONTENT, null));
		service.generateNote(f.answer().getId());
		assertThat(statusOf(f.answer())).isEqualTo("FAILED");

		// 처음 생성이 실패한 뒤 사용자가 완료 뒤에 채팅을 더 하고 재생성한다
		chatAfterCompletion(f.answer(), ChatRole.USER, "완료 뒤 질문");
		chatAfterCompletion(f.answer(), ChatRole.ASSISTANT, "완료 뒤 답");
		assertThat(noteRepository.claimRegenerate(f.answer().getId(), f.user().getId(), NoteStatus.FAILED,
			NoteStatus.PENDING, java.time.Instant.now())).isEqualTo(1);
		service.generateNote(f.answer().getId());

		ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
		verify(aiNoteService, org.mockito.Mockito.times(2)).generate(anyString(), user.capture());
		assertThat(user.getAllValues().get(1)).isEqualTo(user.getAllValues().get(0));
		assertThat(user.getAllValues().get(1)).contains("완료 전 질문").doesNotContain("완료 뒤");
		assertThat(statusOf(f.answer())).isEqualTo("COMPLETED");
	}

	@Test
	void 진행_중인_채팅_저장이_끝날_때까지_기다렸다가_확정된_대화를_입력으로_쓴다() throws Exception {
		Fixture f = fixture();
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, null));
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch commit = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			// 채팅 저장(ChatService.commit)처럼 답변 행을 잠근 채 메시지를 저장했지만 아직 커밋하지 않은 트랜잭션.
			// 메시지의 저장 시각은 학습 완료 시각보다 앞선다(완료 직전에 저장을 시작한 대화)
			Future<?> chatTx = pool.submit(() -> tx.executeWithoutResult(status -> {
				answerRepository.findByIdForUpdate(f.answer().getId());
				ChatMessage saved = chatMessageRepository.saveAndFlush(ChatMessage.builder()
					.answer(answerRepository.getReferenceById(f.answer().getId())).role(ChatRole.USER)
					.content("커밋 직전의 질문").build());
				jdbcTemplate.update("update chat_messages set created_at = (select created_at from learning_notes "
					+ "where answer_id = ?) - interval '1 hour' where id = ?", f.answer().getId(), saved.getId());
				locked.countDown();
				try {
					commit.await(15, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

			Future<?> generation = pool.submit(() -> service.generateNote(f.answer().getId()));
			Thread.sleep(700);
			// 채팅 저장이 답변 행을 잡고 있는 동안 생성은 입력을 읽지 못하고 기다린다(AI도 아직 부르지 않는다)
			assertThat(generation.isDone()).as("채팅 저장이 끝나기 전에는 기다려야 한다").isFalse();
			verifyNoInteractions(aiNoteService);

			commit.countDown();
			chatTx.get(10, TimeUnit.SECONDS);
			generation.get(10, TimeUnit.SECONDS);

			// 커밋된 뒤에 읽으므로 그 메시지가 입력에 들어간다(잠그지 않으면 아직 보이지 않아 빠진다)
			ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
			verify(aiNoteService).generate(anyString(), user.capture());
			assertThat(user.getValue()).contains("<chat_message>커밋 직전의 질문</chat_message>");
			assertThat(statusOf(f.answer())).isEqualTo("COMPLETED");
		} finally {
			commit.countDown();
			pool.shutdownNow();
		}
	}

	@Test
	void 채팅이_없으면_프롬프트에서_채팅_대화_블록과_채팅_섹션을_뺀다() {
		Fixture f = fixture();
		when(aiNoteService.generate(anyString(), anyString())).thenReturn(new NoteResult(NOTE_CONTENT, null));

		service.generateNote(f.answer().getId());

		ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
		verify(aiNoteService).generate(anyString(), user.capture());
		assertThat(user.getValue()).doesNotContain("[채팅 대화]").doesNotContain("채팅에서 정리한 내용");
	}

	// ---------- 실패 ----------

	@Test
	void AI_호출이_실패하면_FAILED가_되고_답변과_채팅은_보존되며_사용량은_남기지_않는다() {
		Fixture f = fixture();
		chat(f.answer(), ChatRole.USER, "내 질문");
		chat(f.answer(), ChatRole.ASSISTANT, "AI 답");
		when(aiNoteService.generate(anyString(), anyString()))
			.thenThrow(new AiFeedbackException("AI 호출에 실패했습니다.", new IllegalStateException(), null));

		service.generateNote(f.answer().getId());

		assertThat(statusOf(f.answer())).isEqualTo("FAILED");
		assertThat(contentOf(f.answer())).isNull();
		assertThat(usageLogs(f.answer())).isEmpty();
		// 답변, 피드백 항목, 채팅은 그대로다
		assertThat(answerRepository.findById(f.answer().getId()).orElseThrow().getContent()).isEqualTo(ANSWER_CONTENT);
		assertThat(itemRepository.findByAnswerIdOrderByIdAsc(f.answer().getId())).hasSize(4);
		assertThat(chatMessageRepository.findByAnswerIdOrderByIdAsc(f.answer().getId())).hasSize(2);
	}

	@Test
	void 토큰_한도로_잘린_응답은_저장하지_않고_FAILED로_남기되_이미_쓴_토큰은_기록한다() {
		Fixture f = fixture();
		when(aiNoteService.generate(anyString(), anyString())).thenThrow(
			new AiFeedbackException("AI 응답이 정상적으로 끝나지 않았습니다. 종료 사유: max_tokens", null, new TokenUsage(900, 4096)));

		service.generateNote(f.answer().getId());

		assertThat(statusOf(f.answer())).isEqualTo("FAILED");
		assertThat(contentOf(f.answer())).isNull();
		assertThat(usageLogs(f.answer())).hasSize(1);
		assertThat(usageLogs(f.answer()).get(0)).containsEntry("feature", "NOTE")
			.containsEntry("prompt_tokens", 900).containsEntry("completion_tokens", 4096);
	}

	@Test
	void 예상_밖의_오류도_밖으로_새지_않고_FAILED로_남긴다() {
		Fixture f = fixture();
		when(aiNoteService.generate(anyString(), anyString())).thenThrow(new IllegalStateException("예상 밖"));

		// 학습 완료와 분리된 스레드에서 도는 리스너 쪽 진입점이다. 예외를 던지지 않아야 한다
		generator.generate(f.answer().getId());

		assertThat(statusOf(f.answer())).isEqualTo("FAILED");
		assertThat(contentOf(f.answer())).isNull();
	}

	// ---------- 건너뛰는 경우 ----------

	@Test
	void PENDING이_아니면_AI를_부르지_않는다() {
		Fixture f = fixture();
		jdbcTemplate.update("update learning_notes set status = 'COMPLETED'::note_status, content = ? where answer_id = ?",
			"이미 있는 노트", f.answer().getId());

		service.generateNote(f.answer().getId());

		verifyNoInteractions(aiNoteService);
		assertThat(contentOf(f.answer())).isEqualTo("이미 있는 노트");
	}

	@Test
	void 노트_행이_없으면_AI를_부르지_않는다() {
		Fixture f = fixture();
		jdbcTemplate.update("delete from learning_notes where answer_id = ?", f.answer().getId());

		service.generateNote(f.answer().getId());

		verifyNoInteractions(aiNoteService);
	}

	@Test
	void 삭제된_답변이면_AI를_부르지_않는다() {
		Fixture f = fixture();
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", f.answer().getId());

		service.generateNote(f.answer().getId());

		verify(aiNoteService, never()).generate(anyString(), anyString());
	}

	@Test
	void AI를_기다리는_사이_다른_작업이_상태를_바꿨다면_내_결과는_버리고_사용량만_기록한다() {
		Fixture f = fixture();
		when(aiNoteService.generate(anyString(), anyString())).thenAnswer(invocation -> {
			// 생성이 AI를 기다리는 동안 복구 작업이 노트를 FAILED로 되돌린 상황
			jdbcTemplate.update("update learning_notes set status = 'FAILED'::note_status where answer_id = ?",
				f.answer().getId());
			return new NoteResult(NOTE_CONTENT, new TokenUsage(900, 600));
		});

		service.generateNote(f.answer().getId());

		assertThat(statusOf(f.answer())).isEqualTo("FAILED");
		assertThat(contentOf(f.answer())).isNull();
		// AI를 호출해 토큰은 썼으므로 사용량은 남는다
		assertThat(usageLogs(f.answer())).hasSize(1);
	}
}
