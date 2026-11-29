package com.example.iknewit.onboarding;

import com.example.iknewit.onboarding.dto.OnboardingRequest;
import com.example.iknewit.onboarding.dto.OnboardingStatusResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "온보딩", description = "가입 직후 분야·수준·알림 설정")
@RestController
@RequestMapping("/onboarding")
public class OnboardingController {

	private final OnboardingService onboardingService;

	public OnboardingController(OnboardingService onboardingService) {
		this.onboardingService = onboardingService;
	}

	@Operation(summary = "온보딩 완료",
		description = "관심 분야·수준, 알림 시각, 타임존을 저장하고 온보딩을 완료 처리합니다. 가입 직후 1회만 호출할 수 있습니다. "
			+ "notifyAt이 없으면 알림을 꺼 둔 상태로 저장합니다. 분야는 OS, Network, DB, DataStructure, Algorithm, Java, Python, "
			+ "JavaScript, TypeScript, CppLang, Spring, React, NodeJS 중에서 중복 없이 선택합니다.")
	@ApiResponse(responseCode = "200", description = "완료 (본문 없음)")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(분야 없음·지원하지 않는 분야·중복 분야·수준 누락·잘못된 타임존/시각)")
	@ApiResponse(responseCode = "409", description = "ONBOARDING_ALREADY_DONE(이미 완료)")
	@PostMapping("/complete")
	public void complete(@AuthenticationPrincipal String userId, @Valid @RequestBody OnboardingRequest request) {
		onboardingService.completeOnboarding(userId, request);
	}

	@Operation(summary = "온보딩 완료 여부", description = "로그인 직후 온보딩 화면으로 보낼지 판단하는 데 씁니다.")
	@ApiResponse(responseCode = "200", description = "조회 성공")
	@GetMapping("/status")
	public OnboardingStatusResponse status(@AuthenticationPrincipal String userId) {
		return onboardingService.getStatus(userId);
	}
}
