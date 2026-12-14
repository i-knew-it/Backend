package com.example.iknewit.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.iknewit.auth.jwt.JwtProvider;
import com.example.iknewit.common.TestNicknames;
import com.example.iknewit.storage.ObjectStorage;
import com.example.iknewit.storage.ObjectStorage.StoredObject;
import com.github.f4b6a3.ulid.UlidCreator;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 프로필 이미지. 저장소는 가짜로 바꿔 호출만 확인한다(실제 MinIO 업로드는 로컬에서 따로 확인).
// 트랜잭션 롤백 테스트지만, 커밋 뒤 파일 정리를 확인하는 테스트는 TestTransaction으로 실제 커밋하고 직접 지운다
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProfileImageApiTest {

	private static final String READ_URL = "http://storage.test/read";

	@Autowired
	MockMvc mockMvc;
	@Autowired
	UserRepository userRepository;
	@Autowired
	AccountPurgeService purgeService;
	@Autowired
	AccountDeletionPolicy deletionPolicy;
	@Autowired
	JwtProvider jwtProvider;
	@Autowired
	JdbcTemplate jdbcTemplate;
	@Autowired
	EntityManager entityManager;
	@MockitoBean
	ObjectStorage storage;

	@BeforeEach
	void storageUp() throws Exception {
		when(storage.enabled()).thenReturn(true);
		when(storage.presignUpload(anyString(), anyString(), anyLong(), any(Duration.class)))
			.thenReturn(URI.create("http://storage.test/upload").toURL());
		when(storage.presignRead(anyString(), any(Duration.class))).thenReturn(URI.create(READ_URL).toURL());
	}

	private User saveUser() {
		return userRepository.saveAndFlush(User.builder()
			.email("pi-" + UUID.randomUUID() + "@example.com").passwordHash("{bcrypt}x")
			.nickname(TestNicknames.unique("사진")).provider(AuthProvider.EMAIL).timezone("Asia/Seoul").build());
	}

	private String bearer(User user) {
		return "Bearer " + jwtProvider.createAccessToken(user.getId());
	}

	private ResultActions uploadUrl(User user, String body) throws Exception {
		return mockMvc.perform(post("/users/me/profile-image/upload-url").header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions confirm(User user, String key) throws Exception {
		return mockMvc.perform(put("/users/me/profile-image").header(HttpHeaders.AUTHORIZATION, bearer(user))
			.contentType(MediaType.APPLICATION_JSON).content("{\"key\":\"" + key + "\"}"));
	}

	private String pendingKey(User user, String ext) {
		return "pending/" + user.getId() + "/" + UlidCreator.getMonotonicUlid() + "." + ext;
	}

	private String storedKey(User user) {
		return jdbcTemplate.queryForObject("select profile_image_key from users where id = ?", String.class, user.getId());
	}

	// ---------- 업로드 주소 ----------

	@Test
	void 업로드_주소는_내_pending_경로에_형식과_크기를_서명해서_준다() throws Exception {
		User user = saveUser();

		String body = uploadUrl(user, "{\"contentType\":\"image/png\",\"size\":1000}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.uploadUrl").value("http://storage.test/upload"))
			.andExpect(jsonPath("$.contentType").value("image/png"))
			.andExpect(jsonPath("$.expiresInSeconds").value(300))
			.andReturn().getResponse().getContentAsString();

		String key = JsonPath.read(body, "$.key");
		assertThat(key).matches("pending/" + user.getId() + "/[0-9A-HJKMNP-TV-Z]{26}\\.png");
		verify(storage).presignUpload(eq(key), eq("image/png"), eq(1000L), eq(Duration.ofMinutes(5)));
	}

	@Test
	void 지원하지_않는_형식이나_크기는_400이다() throws Exception {
		User user = saveUser();

		for (String body : new String[] {"{\"contentType\":\"image/gif\",\"size\":1000}",
			"{\"contentType\":\"image/png\",\"size\":0}", "{\"contentType\":\"image/png\",\"size\":2097153}",
			"{\"contentType\":\"image/png\"}", "{\"size\":1000}"}) {
			uploadUrl(user, body).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		}
		verify(storage, never()).presignUpload(anyString(), anyString(), anyLong(), any(Duration.class));
	}

	@Test
	void 저장소가_꺼져_있으면_503이고_내_정보의_이미지는_null이다() throws Exception {
		when(storage.enabled()).thenReturn(false);
		User user = saveUser();

		uploadUrl(user, "{\"contentType\":\"image/png\",\"size\":1000}").andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.error.code").value("STORAGE_UNAVAILABLE"));
		confirm(user, pendingKey(user, "png")).andExpect(status().isServiceUnavailable());
		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(jsonPath("$.profileImageUrl").doesNotExist());
	}

	// ---------- 저장 ----------

	@Test
	void 올린_파일이_맞으면_정식_경로로_옮겨_저장하고_읽기_주소를_준다() throws Exception {
		User user = saveUser();
		String key = pendingKey(user, "png");
		when(storage.head(key)).thenReturn(Optional.of(new StoredObject(1000, "image/png")));

		confirm(user, key)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.profileImageUrl").value(READ_URL));

		entityManager.flush();
		String finalKey = storedKey(user);
		// 정식 key는 pending과 다른 새 ULID다
		assertThat(finalKey).matches("profile-images/" + user.getId() + "/[0-9A-Z]{26}\\.png")
			.isNotEqualTo(key.replace("pending/", "profile-images/"));
		verify(storage).copy(key, finalKey);
		mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(jsonPath("$.profileImageUrl").value(READ_URL));
	}

	@Test
	void 남의_경로나_형식이_틀린_key는_저장소를_부르지_않고_400이다() throws Exception {
		User user = saveUser();
		User other = saveUser();

		for (String key : new String[] {pendingKey(other, "png"), "profile-images/" + user.getId() + "/x.png",
			"pending/" + user.getId() + "/not-ulid.png", pendingKey(user, "gif"), "../" + pendingKey(user, "png")}) {
			confirm(user, key).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		}
		verify(storage, never()).head(anyString());
	}

	@Test
	void 파일이_없거나_형식_크기가_다르면_400이고_맞지_않는_파일은_롤백_때_지운다() throws Exception {
		User user = saveUser();
		String missing = pendingKey(user, "png");
		when(storage.head(missing)).thenReturn(Optional.empty());
		String wrongType = pendingKey(user, "png");
		when(storage.head(wrongType)).thenReturn(Optional.of(new StoredObject(1000, "image/jpeg")));
		String tooBig = pendingKey(user, "webp");
		when(storage.head(tooBig)).thenReturn(Optional.of(new StoredObject(3_000_000, "image/webp")));
		// 삭제가 저장소 오류로 실패해도 응답은 약속한 400이어야 한다(PR #86 리뷰)
		doThrow(new RuntimeException("storage down")).when(storage).delete(tooBig);
		TestTransaction.flagForCommit();
		TestTransaction.end();
		try {
			// 요청은 자기 트랜잭션에서 롤백되고, 롤백 정리가 맞지 않는 파일을 지운다
			confirm(user, missing).andExpect(status().isBadRequest());
			confirm(user, wrongType).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
			confirm(user, tooBig).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

			verify(storage).delete(wrongType);
			verify(storage).delete(tooBig);
			verify(storage, never()).delete(missing);
			verify(storage, never()).copy(anyString(), anyString());
			assertThat(storedKey(user)).isNull();
		} finally {
			jdbcTemplate.update("delete from users where id = ?", user.getId());
		}
	}

	@Test
	void 같은_업로드를_다시_확정하면_새_경로로_복사하고_지금_이미지를_덮어쓰지_않는다() throws Exception {
		User user = saveUser();
		String key = pendingKey(user, "png");
		when(storage.head(key)).thenReturn(Optional.of(new StoredObject(1000, "image/png")));
		TestTransaction.flagForCommit();
		TestTransaction.end();
		try {
			// pending 삭제가 실패했거나 아직 유효한 업로드 주소로 다시 올려서 같은 key를 두 번 확정한다
			confirm(user, key).andExpect(status().isOk());
			String first = storedKey(user);
			confirm(user, key).andExpect(status().isOk());
			String second = storedKey(user);

			assertThat(second).isNotEqualTo(first);
			verify(storage).copy(key, first);
			verify(storage).copy(key, second);
			// 지금 이미지(first)에 복사하지 않으므로 두 번째 요청이 롤백돼도 first는 그대로다. 커밋됐으니 first는 지운다
			verify(storage).delete(first);
			verify(storage, never()).delete(second);
		} finally {
			jdbcTemplate.update("delete from users where id = ?", user.getId());
		}
	}

	@Test
	void 복사가_실패하면_롤백_때_대상_파일을_지우고_이전_이미지는_그대로다() throws Exception {
		User user = saveUser();
		String previous = "profile-images/" + user.getId() + "/" + UlidCreator.getMonotonicUlid() + ".jpg";
		jdbcTemplate.update("update users set profile_image_key = ? where id = ?", previous, user.getId());
		entityManager.clear();
		String key = pendingKey(user, "png");
		when(storage.head(key)).thenReturn(Optional.of(new StoredObject(1000, "image/png")));
		// 복사 응답을 못 받은 경우: 대상 파일이 만들어졌을 수도 있다
		doThrow(new RuntimeException("copy response lost")).when(storage).copy(eq(key), anyString());
		TestTransaction.flagForCommit();
		TestTransaction.end();
		try {
			// 처리되지 않은 저장소 예외(실제 서버에서는 500). MockMvc는 그대로 던진다
			assertThatThrownBy(() -> confirm(user, key)).hasRootCauseMessage("copy response lost");

			ArgumentCaptor<String> target = ArgumentCaptor.forClass(String.class);
			verify(storage).copy(eq(key), target.capture());
			verify(storage).delete(target.getValue());
			verify(storage, never()).delete(previous);
			verify(storage, never()).delete(key);
			assertThat(storedKey(user)).isEqualTo(previous);
		} finally {
			jdbcTemplate.update("delete from users where id = ?", user.getId());
		}
	}

	@Test
	void 커밋되면_이전_이미지와_pending_파일을_지운다() throws Exception {
		User user = saveUser();
		String previous = "profile-images/" + user.getId() + "/" + UlidCreator.getMonotonicUlid() + ".jpg";
		jdbcTemplate.update("update users set profile_image_key = ? where id = ?", previous, user.getId());
		entityManager.clear();
		String key = pendingKey(user, "png");
		when(storage.head(key)).thenReturn(Optional.of(new StoredObject(1000, "image/png")));
		TestTransaction.flagForCommit();
		TestTransaction.end();
		try {
			// 요청은 자기 트랜잭션에서 커밋된다
			confirm(user, key).andExpect(status().isOk());

			verify(storage).delete(key);
			verify(storage).delete(previous);
			verify(storage, never()).delete(storedKey(user));
		} finally {
			jdbcTemplate.update("delete from users where id = ?", user.getId());
		}
	}

	// ---------- 삭제 ----------

	@Test
	void 이미지를_지우면_기본_이미지로_돌아가고_없어도_204이다() throws Exception {
		User user = saveUser();
		jdbcTemplate.update("update users set profile_image_key = ? where id = ?",
			"profile-images/" + user.getId() + "/" + UlidCreator.getMonotonicUlid() + ".png", user.getId());
		entityManager.clear();

		mockMvc.perform(delete("/users/me/profile-image").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isNoContent());
		entityManager.flush();
		assertThat(storedKey(user)).isNull();
		mockMvc.perform(delete("/users/me/profile-image").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isNoContent());
	}

	@Test
	void 저장소가_꺼져_있으면_이미지_삭제도_503이고_key는_그대로다() throws Exception {
		when(storage.enabled()).thenReturn(false);
		User user = saveUser();
		String image = "profile-images/" + user.getId() + "/" + UlidCreator.getMonotonicUlid() + ".png";
		jdbcTemplate.update("update users set profile_image_key = ? where id = ?", image, user.getId());
		entityManager.clear();

		mockMvc.perform(delete("/users/me/profile-image").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.error.code").value("STORAGE_UNAVAILABLE"));
		assertThat(storedKey(user)).isEqualTo(image);
	}

	@Test
	void 탈퇴한_계정은_401이다() throws Exception {
		User user = saveUser();
		jdbcTemplate.update("update users set deleted_at = now() where id = ?", user.getId());
		entityManager.clear();

		uploadUrl(user, "{\"contentType\":\"image/png\",\"size\":1000}").andExpect(status().isUnauthorized());
		confirm(user, pendingKey(user, "png")).andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/users/me/profile-image").header(HttpHeaders.AUTHORIZATION, bearer(user)))
			.andExpect(status().isUnauthorized());
	}

	// ---------- 완전 삭제 ----------

	@Test
	void 유예가_끝난_계정을_완전히_지우면_커밋_뒤에_프로필_이미지도_지운다() throws Exception {
		User user = saveUser();
		String image = "profile-images/" + user.getId() + "/" + UlidCreator.getMonotonicUlid() + ".png";
		jdbcTemplate.update("update users set profile_image_key = ?, deleted_at = ? where id = ?", image,
			java.sql.Timestamp.from(Instant.now().minus(Duration.ofDays(31))), user.getId());
		entityManager.clear();
		TestTransaction.flagForCommit();
		TestTransaction.end();

		assertThat(purgeService.purge(user.getId(), deletionPolicy.cutoff(Instant.now()))).isTrue();

		verify(storage).delete(image);
	}
}
