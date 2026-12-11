package com.example.iknewit.user;

import com.example.iknewit.user.dto.UserResponse;
import com.example.iknewit.user.dto.UserSettingsRequest;
import com.example.iknewit.user.dto.UserSettingsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "User", description = "내 정보")
@RestController
@RequestMapping("/users")
public class UserController {

	private final UserService userService;
	private final UserSettingsService settingsService;

	public UserController(UserService userService, UserSettingsService settingsService) {
		this.userService = userService;
		this.settingsService = settingsService;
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
}
