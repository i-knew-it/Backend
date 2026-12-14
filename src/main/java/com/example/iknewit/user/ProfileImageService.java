package com.example.iknewit.user;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.storage.ObjectStorage;
import com.example.iknewit.storage.ObjectStorage.StoredObject;
import com.example.iknewit.storage.StorageCleanup;
import com.example.iknewit.user.dto.ProfileImageUploadRequest;
import com.example.iknewit.user.dto.ProfileImageUploadResponse;
import com.github.f4b6a3.ulid.UlidCreator;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필 이미지. 브라우저가 서버가 발급한 업로드 주소(Presigned PUT)로 저장소에 직접 올리고, 확인 요청에서 서버가 실제 파일을
 * 검사한 뒤 정식 경로로 옮겨 저장한다.
 * - 업로드는 pending/{userId}/{ULID}.{확장자}에 한다. 확인되지 않은 업로드는 저장소의 수명 주기 규칙이 하루 뒤 지운다
 * - 확인되면 profile-images/{userId}/{새 ULID}.{확장자}로 복사하고 DB에 key를 저장한다. 이전 이미지와 pending 파일은 커밋 뒤에 지운다
 * - 정식 key는 확인할 때마다 새로 만든다. 같은 업로드를 다시 확인해도 지금 이미지를 덮어쓰지 않아서, 그 요청이 롤백되면 이전 이미지가 그대로 남는다
 * - 버킷은 비공개이고 읽기는 짧은 Presigned GET 주소로 준다(GET /users/me의 profileImageUrl)
 */
@Service
public class ProfileImageService {

	static final long MAX_SIZE = 2L * 1024 * 1024;
	// 받는 형식과 저장할 확장자
	static final Map<String, String> EXTENSIONS = Map.of("image/png", "png", "image/jpeg", "jpg", "image/webp", "webp");
	private static final String ULID = "[0-9A-HJKMNP-TV-Z]{26}";
	private static final String EXT = "(png|jpg|webp)";

	private final UserRepository userRepository;
	private final ObjectStorage storage;
	private final StorageCleanup cleanup;
	private final Duration uploadTtl;

	public ProfileImageService(UserRepository userRepository, ObjectStorage storage, StorageCleanup cleanup,
		@Value("${storage.upload-url-ttl:PT5M}") Duration uploadTtl) {
		this.userRepository = userRepository;
		this.storage = storage;
		this.cleanup = cleanup;
		this.uploadTtl = uploadTtl;
	}

	/** 업로드 주소 발급. 형식·크기를 서명에 넣어서 그 형식·크기로만 올릴 수 있다. */
	@Transactional(readOnly = true)
	public ProfileImageUploadResponse requestUpload(String userId, ProfileImageUploadRequest request) {
		requireActiveUser(userId);
		requireEnabled();
		String extension = EXTENSIONS.get(request.contentType());
		if (extension == null) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "이미지는 png, jpeg, webp만 올릴 수 있습니다.");
		}
		if (request.size() < 1 || request.size() > MAX_SIZE) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "이미지는 2MB 이하여야 합니다.");
		}
		String key = "pending/" + userId + "/" + UlidCreator.getMonotonicUlid() + "." + extension;
		return new ProfileImageUploadResponse(
			storage.presignUpload(key, request.contentType(), request.size(), uploadTtl).toString(),
			key, request.contentType(), uploadTtl.toSeconds());
	}

	/**
	 * 올린 파일을 확인하고 프로필 이미지로 정한다. key는 내 pending 경로여야 하고, 실제 파일이 있고 형식·크기가 맞아야 한다
	 * (맞지 않으면 그 파일을 지우고 400). 사용자 행을 잠가 같은 사용자의 변경이 겹치지 않게 한다.
	 */
	@Transactional
	public void confirm(String userId, String key) {
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		requireEnabled();
		Matcher matcher = Pattern.compile("pending/" + Pattern.quote(userId) + "/" + ULID + "\\." + EXT)
			.matcher(key == null ? "" : key);
		if (!matcher.matches()) {
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "업로드한 이미지 정보가 올바르지 않습니다.");
		}
		StoredObject stored = storage.head(key)
			.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_ERROR, "업로드한 이미지를 찾을 수 없습니다. 다시 올려주세요."));
		String extension = matcher.group(1);
		if (stored.size() < 1 || stored.size() > MAX_SIZE || !extension.equals(EXTENSIONS.get(stored.contentType()))) {
			// 맞지 않는 파일은 이 요청이 롤백될 때 지운다. 바로 지우다 저장소 오류가 나면 약속한 400 대신 500이 되기 때문이다
			cleanup.register(List.of(), List.of(key));
			throw new ApiException(ErrorCode.VALIDATION_ERROR, "이미지는 png, jpeg, webp 형식의 2MB 이하 파일만 쓸 수 있습니다.");
		}

		// 정식 key는 매번 새 ULID로 만든다. pending의 ULID를 그대로 쓰면 같은 업로드를 다시 확인할 때 지금 이미지를 덮어써서,
		// 그 뒤 롤백되면 DB는 이전 key를 가리키는데 내용은 새 파일로 바뀐 채 되돌릴 수 없다(PR #86 2차 리뷰)
		String finalKey = "profile-images/" + userId + "/" + UlidCreator.getMonotonicUlid() + "." + extension;
		String previous = user.getProfileImageKey();
		// 정리는 복사보다 먼저 등록한다. 복사 응답을 못 받고 예외가 나도 대상 파일이 이미 만들어졌을 수 있어서다.
		// 커밋되면 pending 파일과 이전 이미지를, 롤백되면 복사한 파일을 지운다(finalKey는 새 key라 previous와 겹치지 않는다)
		cleanup.register(Arrays.asList(key, previous), List.of(finalKey));
		storage.copy(key, finalKey);
		user.changeProfileImageKey(finalKey);
	}

	/**
	 * 프로필 이미지를 지우고 기본 이미지로 돌아간다. 파일은 커밋 뒤에 지운다. 이미지가 없어도 성공이다.
	 * 저장소가 꺼져 있으면 503이다(DB key만 지우면 파일을 지울 방법이 사라진다).
	 */
	@Transactional
	public void remove(String userId) {
		User user = userRepository.findByIdForUpdate(userId)
			.orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
		requireEnabled();
		String previous = user.getProfileImageKey();
		if (previous == null) {
			return;
		}
		user.changeProfileImageKey(null);
		cleanup.register(List.of(previous), List.of());
	}

	private void requireEnabled() {
		if (!storage.enabled()) {
			throw new ApiException(ErrorCode.STORAGE_UNAVAILABLE);
		}
	}

	private void requireActiveUser(String userId) {
		if (userRepository.findByIdAndDeletedAtIsNull(userId).isEmpty()) {
			throw new ApiException(ErrorCode.TOKEN_INVALID);
		}
	}
}
