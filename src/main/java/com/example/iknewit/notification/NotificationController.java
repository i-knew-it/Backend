package com.example.iknewit.notification;

import com.example.iknewit.notification.dto.FcmTokenRequest;
import com.example.iknewit.notification.dto.NotificationSettingsRequest;
import com.example.iknewit.notification.dto.NotificationSettingsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "알림", description = "FCM Web Push 토큰 등록과 알림 설정")
@RestController
@RequestMapping("/notifications")
public class NotificationController {

	private final NotificationService notificationService;

	public NotificationController(NotificationService notificationService) {
		this.notificationService = notificationService;
	}

	@Operation(summary = "FCM 토큰 등록",
		description = "브라우저가 FCM에서 받은 등록 토큰을 저장합니다. 같은 토큰을 다시 보내면 갱신만 하므로 로그인할 때마다 호출해도 "
			+ "됩니다. 사용자당 최대 5개(멀티 디바이스)이고, 넘으면 가장 오래전에 등록·갱신된 토큰부터 지웁니다. 다른 계정이 쓰던 "
			+ "토큰이면 지금 계정으로 옮겨집니다. 서버가 FCM으로 보낼 때 만료·미등록으로 판명된 토큰은 자동으로 지워지므로 "
			+ "프론트는 토큰이 바뀌면 다시 등록하면 됩니다.")
	@ApiResponse(responseCode = "200", description = "등록 (본문 없음)")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(토큰 없음·512자 초과·사용할 수 없는 문자)")
	@PostMapping("/fcm-token")
	public void registerToken(@AuthenticationPrincipal String userId, @Valid @RequestBody FcmTokenRequest request) {
		notificationService.registerToken(userId, request);
	}

	@Operation(summary = "FCM 토큰 삭제",
		description = "로그아웃할 때 이 기기의 토큰을 지워 이전 계정의 알림이 이 기기로 가지 않게 합니다. 본인 소유의 토큰만 지우고, "
			+ "없는 토큰이거나 다른 계정의 토큰이어도 아무 일도 하지 않고 똑같이 204로 응답합니다(어느 쪽인지 알려 주지 않습니다). "
			+ "요청 본문은 토큰 등록과 같고 deviceInfo는 무시합니다. **로그아웃 요청보다 먼저, Access Token이 유효할 때 호출해야 "
			+ "합니다.** 로그아웃으로 Access Token을 잃은 뒤에는 인증이 되지 않아 호출할 수 없습니다.")
	@ApiResponse(responseCode = "204", description = "삭제 또는 무시 (본문 없음, 없는 토큰·남의 토큰도 같은 응답)")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(토큰 없음·512자 초과·사용할 수 없는 문자)")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@DeleteMapping("/fcm-token")
	public void deleteToken(@AuthenticationPrincipal String userId, @Valid @RequestBody FcmTokenRequest request) {
		notificationService.deleteToken(userId, request);
	}

	@Operation(summary = "알림 설정 조회", description = "알림 사용 여부와 알림 시각(사용자 타임존 기준, 'HH:mm')을 돌려줍니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@ApiResponse(responseCode = "403", description = "ONBOARDING_REQUIRED(온보딩 미완료)")
	@GetMapping("/settings")
	public NotificationSettingsResponse getSettings(@AuthenticationPrincipal String userId) {
		return notificationService.getSettings(userId);
	}

	@Operation(summary = "알림 설정 변경",
		description = "값을 보낸 항목만 바꿉니다(enabled, notifyAt). notifyAt은 'HH:mm' 형식의 사용자 타임존 기준 시각이고 초는 "
			+ "버립니다. 타임존은 온보딩에서 한 번 저장되고 지금은 바꾸는 API가 없습니다. 알림은 설정한 시각부터 30분 안이면(설정 시각이 속한 현지 날짜 안에서만, "
			+ "자정에 끝납니다) 발송 대상이 되어 하루 한 번 보냅니다. 30분은 발송 대상을 고르는 조건이지 도착 시한이 아니라서 실제 도착 시각은 서버 주기와 FCM·기기 상태에 "
			+ "따라 늦어질 수 있고 보장되지 않습니다. 오늘 이미 보냈다면 시각을 바꿔도 내일부터 적용됩니다.")
	@ApiResponse(responseCode = "200", description = "변경 후 설정")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(잘못된 시각 형식)")
	@ApiResponse(responseCode = "403", description = "ONBOARDING_REQUIRED(온보딩 미완료)")
	@PatchMapping("/settings")
	public NotificationSettingsResponse updateSettings(@AuthenticationPrincipal String userId,
		@RequestBody NotificationSettingsRequest request) {
		return notificationService.updateSettings(userId, request);
	}
}
