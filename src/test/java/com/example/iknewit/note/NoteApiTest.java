package com.example.iknewit.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.answer.Answer;
import com.example.iknewit.answer.AnswerRepository;
import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.LevelType;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.question.Question;
import com.example.iknewit.question.QuestionRepository;
import com.example.iknewit.question.QuestionSource;
import com.example.iknewit.user.AuthProvider;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 로컬 DB가 떠 있어야 하고 local 프로필로 실행. 트랜잭션 롤백이라 DB에 데이터가 남지 않는다
// (롤백되므로 커밋 후 실행되는 노트 생성 리스너는 동작하지 않고, 발행된 생성 시작 이벤트는 RecordApplicationEvents로 확인한다)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@RecordApplicationEvents
class NoteApiTest {

	private static final String CONTENT = "## 프로세스와 스레드\n날짜: 2026-12-03 | 분야: OS | 수준: BEGINNER";

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	QuestionRepository questionRepository;
	@Autowired
	AnswerRepository answerRepository;
	@Autowired
	LearningNoteRepository noteRepository;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;
	@Autowired
	ApplicationEvents events;

	private final String tag = "NA-" + UUID.randomUUID().toString().substring(0, 8);
	private int dayOffset = 0;

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("na-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("노트API")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	// 사용자당 하루 1건(부분 UNIQUE 인덱스)이라 같은 사용자의 답변은 날짜를 하루씩 달리한다
	private Answer saveAnswer(User user) {
		Question question = questionRepository.saveAndFlush(Question.builder()
			.conceptTag(tag).difficulty(LevelType.BEGINNER).source(QuestionSource.PRESET)
			.content("노트 질문 " + UUID.randomUUID()).evaluationCriteria(Map.of()).build());
		return answerRepository.saveAndFlush(Answer.builder()
			.userId(user.getId()).questionId(question.getId()).content("프로세스는 독립된 메모리 공간을 가진다")
			.answeredDate(LocalDate.now().minusDays(dayOffset++)).build());
	}

	// 지정한 상태의 노트를 만든다(COMPLETED면 내용이 있고, 그 외에는 null)
	private LearningNote saveNote(User user, Answer answer, NoteStatus status) {
		noteRepository.saveAndFlush(LearningNote.builder().answerId(answer.getId()).userId(user.getId()).build());
		jdbcTemplate.update("update learning_notes set status = ?::note_status, content = ? where answer_id = ?",
			status.name(), status == NoteStatus.COMPLETED ? CONTENT : null, answer.getId());
		entityManager.clear();
		return noteRepository.findByAnswerId(answer.getId()).orElseThrow();
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions getNote(User user, String answerId) throws Exception {
		return mockMvc.perform(get("/notes/" + answerId).header(HttpHeaders.AUTHORIZATION, bearer(user)));
	}

	private ResultActions regenerate(User user, String answerId) throws Exception {
		return mockMvc.perform(post("/notes/" + answerId + "/regenerate").header(HttpHeaders.AUTHORIZATION, bearer(user)));
	}

	private String statusOf(Answer answer) {
		return jdbcTemplate.queryForObject("select status::text from learning_notes where answer_id = ?", String.class,
			answer.getId());
	}

	private Instant updatedAtOf(Answer answer) {
		return jdbcTemplate.queryForObject("select updated_at from learning_notes where answer_id = ?", Timestamp.class,
			answer.getId()).toInstant();
	}

	// ---------- 조회 ----------

	@Test
	void 완료된_노트는_마크다운_본문을_내려준다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveNote(user, answer, NoteStatus.COMPLETED);

		getNote(user, answer.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.answerId").value(answer.getId()))
			.andExpect(jsonPath("$.status").value("COMPLETED"))
			.andExpect(jsonPath("$.content").value(CONTENT));
	}

	@Test
	void 생성_중이거나_실패한_노트는_content가_null이다() throws Exception {
		User user = saveUser();
		Answer pending = saveAnswer(user);
		saveNote(user, pending, NoteStatus.PENDING);
		Answer failed = saveAnswer(user);
		saveNote(user, failed, NoteStatus.FAILED);

		getNote(user, pending.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.content").doesNotExist());
		getNote(user, failed.getId())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("FAILED"))
			.andExpect(jsonPath("$.content").doesNotExist());
	}

	@Test
	void 내_답변이지만_노트가_없으면_404_NOTE_NOT_FOUND다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);

		getNote(user, answer.getId())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("NOTE_NOT_FOUND"))
			.andExpect(jsonPath("$.error.message").isNotEmpty());
	}

	@Test
	void 남의_노트는_조회할_수_없다() throws Exception {
		User owner = saveUser();
		User other = saveUser();
		Answer answer = saveAnswer(owner);
		saveNote(owner, answer, NoteStatus.COMPLETED);

		getNote(other, answer.getId())
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.content").doesNotExist());
	}

	@Test
	void 없는_답변과_삭제된_답변은_남의_답변과_같은_403이다() throws Exception {
		User user = saveUser();
		Answer deleted = saveAnswer(user);
		saveNote(user, deleted, NoteStatus.COMPLETED);
		jdbcTemplate.update("update answers set deleted_at = now() where id = ?", deleted.getId());
		entityManager.clear();

		getNote(user, "0".repeat(26)).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		getNote(user, deleted.getId()).andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
	}

	@Test
	void 토큰이_없으면_401이고_탈퇴한_계정은_TOKEN_INVALID다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveNote(user, answer, NoteStatus.COMPLETED);

		mockMvc.perform(get("/notes/" + answer.getId())).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/notes/" + answer.getId() + "/regenerate")).andExpect(status().isUnauthorized());

		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
		entityManager.clear();
		getNote(user, answer.getId()).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		regenerate(user, answer.getId()).andExpect(status().isUnauthorized());
	}

	// ---------- 재생성 ----------

	@Test
	void 실패한_노트를_재생성하면_PENDING이_되고_생성_시작_이벤트가_발행된다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveNote(user, answer, NoteStatus.FAILED);
		jdbcTemplate.update("update learning_notes set updated_at = now() - interval '1 hour' where answer_id = ?", answer.getId());
		Instant before = updatedAtOf(answer);

		regenerate(user, answer.getId())
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$.answerId").value(answer.getId()))
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.content").doesNotExist());

		assertThat(statusOf(answer)).isEqualTo("PENDING");
		// 선점하면 updated_at이 갱신되어 복구 스케줄러가 바로 다시 FAILED로 되돌리지 않는다
		assertThat(updatedAtOf(answer)).isAfter(before.plusSeconds(1800));
		assertThat(events.stream(NoteRequested.class).map(NoteRequested::answerId).toList()).containsExactly(answer.getId());
	}

	@Test
	void 생성_중이거나_이미_완료된_노트는_재생성할_수_없고_아무것도_바뀌지_않는다() throws Exception {
		User user = saveUser();
		Answer pending = saveAnswer(user);
		saveNote(user, pending, NoteStatus.PENDING);
		Answer completed = saveAnswer(user);
		saveNote(user, completed, NoteStatus.COMPLETED);

		regenerate(user, pending.getId())
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("NOTE_NOT_REGENERABLE"));
		regenerate(user, completed.getId())
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("NOTE_NOT_REGENERABLE"));

		assertThat(statusOf(pending)).isEqualTo("PENDING");
		assertThat(statusOf(completed)).isEqualTo("COMPLETED");
		assertThat(jdbcTemplate.queryForObject("select content from learning_notes where answer_id = ?", String.class,
			completed.getId())).isEqualTo(CONTENT);
		assertThat(events.stream(NoteRequested.class).count()).isZero();
	}

	@Test
	void 연달아_눌러도_재생성은_한_번만_시작된다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);
		saveNote(user, answer, NoteStatus.FAILED);

		regenerate(user, answer.getId()).andExpect(status().isAccepted());
		regenerate(user, answer.getId()).andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("NOTE_NOT_REGENERABLE"));

		assertThat(events.stream(NoteRequested.class).count()).isEqualTo(1);
	}

	@Test
	void 노트가_없는_내_답변은_재생성도_404다() throws Exception {
		User user = saveUser();
		Answer answer = saveAnswer(user);

		regenerate(user, answer.getId())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("NOTE_NOT_FOUND"));
		assertThat(events.stream(NoteRequested.class).count()).isZero();
	}

	@Test
	void 남의_노트는_재생성할_수_없고_상태도_바뀌지_않는다() throws Exception {
		User owner = saveUser();
		User other = saveUser();
		Answer answer = saveAnswer(owner);
		saveNote(owner, answer, NoteStatus.FAILED);

		regenerate(other, answer.getId())
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

		assertThat(statusOf(answer)).isEqualTo("FAILED");
		assertThat(events.stream(NoteRequested.class).count()).isZero();
	}
}
