package com.example.iknewit.user;

import com.example.iknewit.auth.RefreshCookieFactory;
import com.example.iknewit.user.dto.DeleteAccountRequest;
import com.example.iknewit.user.dto.UserResponse;
import com.example.iknewit.user.dto.UserSettingsRequest;
import com.example.iknewit.user.dto.UserSettingsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "User", description = "내 정보")
@RestController
@RequestMapping("/users")
public class UserController {

	private final UserService userService;
	private final UserSettingsService settingsService;
	private final AccountDeletionService deletionService;
	private final RefreshCookieFactory cookieFactory;

	public UserController(UserService userService, UserSettingsService settingsService,
		AccountDeletionService deletionService, RefreshCookieFactory cookieFactory) {
		this.userService = userService;
		this.settingsService = settingsService;
		this.deletionService = deletionService;
		this.cookieFactory = cookieFactory;
	}

	@Operation(summary = "내 정보 조회",
		description = "Access Token의 사용자 정보를 반환합니다. 새로고침 후 /auth/token/refresh로 토큰을 복구한 뒤, "
			+ "또는 소셜 로그인 직후 사용자 정보를 얻는 용도입니다. 경로에 사용자 ID를 받지 않으므로 항상 본인 정보만 조회됩니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "401", description = "UNAUTHORIZED(토큰 없음), TOKEN_EXPIRED(만료), TOKEN_INVALID(유효하지 않음 또는 탈퇴한 계정)")
	@GetMapping("/me")
	public UserResponse me(@AuthenticationPrincipal String userId) {
		return userService.getMe(userId);
	}

	@Operation(summary = "내 학습 설정 조회", description = "고른 분야와 분야별 수준을 고른 순서대로 내려줍니다(처음 추가한 분야가 앞). 알림 설정은 /notifications/settings입니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "403", description = "ONBOARDING_REQUIRED(온보딩 미완료)")
	@GetMapping("/me/settings")
	public UserSettingsResponse settings(@AuthenticationPrincipal String userId) {
		return settingsService.getSettings(userId);
	}

	@Operation(summary = "내 학습 설정 변경",
		description = "보낸 항목만 바꿉니다. fields를 보내면 분야 목록 전체를 그 목록으로 바꿉니다(추가·제거·수준 변경). "
			+ "검증은 온보딩과 같습니다(1개 이상, 13개 분야, 중복 없음). 오늘의 질문이 이미 정해졌으면 그 질문은 그대로이고 "
			+ "다음 질문부터 적용됩니다. 기존 분야는 처음 고른 순서를 유지하고(요청에서 순서를 바꿔도 그대로), 새 분야는 요청 순서대로 뒤에 붙습니다. 타임존은 바꿀 수 없습니다.")
	@ApiResponse(responseCode = "200", description = "변경 성공 (바뀐 뒤의 설정)")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(빈 목록, 지원하지 않는 분야, 중복, 수준 누락)")
	@ApiResponse(responseCode = "403", description = "ONBOARDING_REQUIRED(온보딩 미완료)")
	@PatchMapping("/me/settings")
	public UserSettingsResponse updateSettings(@AuthenticationPrincipal String userId,
		@Valid @RequestBody UserSettingsRequest request) {
		return settingsService.updateSettings(userId, request);
	}

	@Operation(summary = "탈퇴 확인 인증번호 받기",
		description = "비밀번호가 없는 계정(구글 가입)이 탈퇴할 때 가입 이메일로 6자리 인증번호를 보냅니다(10분 유효). "
			+ "비밀번호로 가입한 계정은 비밀번호로 확인하므로 400입니다. 60초 안에 다시 요청하거나 1시간에 5번을 넘으면 429입니다.")
	@ApiResponse(responseCode = "204", description = "발송 요청 완료")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(비밀번호로 확인하는 계정)")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS(Retry-After: 다시 요청할 수 있을 때까지 초)")
	@PostMapping("/me/deletion-code")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void sendDeletionCode(@AuthenticationPrincipal String userId) {
		deletionService.sendDeletionCode(userId);
	}

	@Operation(summary = "회원 탈퇴",
		description = "본인 확인 뒤 탈퇴 처리합니다. 비밀번호로 가입한 계정은 password, 구글 계정은 메일로 받은 code를 보냅니다. "
			+ "바로 모든 기기에서 로그아웃되고(Refresh 쿠키도 만료) 알림이 멈춥니다. 30일 동안은 로그인 화면에서 복구할 수 있고"
			+ "(로그인하면 409 ACCOUNT_PENDING_DELETION), 30일이 지나면 모든 학습 데이터가 완전히 삭제되어 복구할 수 없습니다.")
	@ApiResponse(responseCode = "204", description = "탈퇴 처리 완료 (30일 유예 시작)")
	@ApiResponse(responseCode = "400", description = "INVALID_PASSWORD(비밀번호 오답), EMAIL_CODE_INVALID(인증번호 오답·만료), "
		+ "VALIDATION_ERROR(계정에 맞는 확인 값이 없음)")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS(비밀번호 5회 오답, 15분 차단)")
	@DeleteMapping("/me")
	public ResponseEntity<Void> deleteMe(@AuthenticationPrincipal String userId,
		@Valid @RequestBody DeleteAccountRequest request, HttpServletRequest http) {
		deletionService.deleteAccount(userId, request, http.getRemoteAddr());
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookieFactory.expire().toString()).build();
	}
}
