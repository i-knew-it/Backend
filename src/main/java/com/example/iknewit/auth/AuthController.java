package com.example.iknewit.auth;

import com.example.iknewit.auth.dto.AuthResponse;
import com.example.iknewit.auth.dto.EmailVerificationCodeRequest;
import com.example.iknewit.auth.dto.ForgotPasswordRequest;
import com.example.iknewit.auth.dto.LoginRequest;
import com.example.iknewit.auth.dto.NicknameCheckResponse;
import com.example.iknewit.auth.dto.ResetPasswordRequest;
import com.example.iknewit.auth.dto.RestoreAccountRequest;
import com.example.iknewit.auth.dto.RestoreCodeRequest;
import com.example.iknewit.auth.dto.SignupRequest;
import com.example.iknewit.auth.dto.TokenResponse;
import com.example.iknewit.auth.dto.VerifyEmailRequest;
import com.example.iknewit.auth.dto.VerifyEmailResponse;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "회원가입, 로그인, 토큰 갱신, 로그아웃 (사용자당 1개 디바이스만 로그인)")
@SecurityRequirements // 이 컨트롤러는 Bearer 토큰 없이 호출 (Swagger의 자물쇠 표시 제거)
@RestController
@RequestMapping("/auth")
public class AuthController {

	private final AuthService authService;
	private final PasswordResetService passwordResetService;
	private final AccountRestoreService restoreService;
	private final SignupVerificationService signupVerification;
	private final RefreshCookieFactory cookieFactory;

	public AuthController(AuthService authService, PasswordResetService passwordResetService,
		AccountRestoreService restoreService, SignupVerificationService signupVerification,
		RefreshCookieFactory cookieFactory) {
		this.authService = authService;
		this.passwordResetService = passwordResetService;
		this.restoreService = restoreService;
		this.signupVerification = signupVerification;
		this.cookieFactory = cookieFactory;
	}

	@Operation(summary = "가입 이메일 인증번호 받기",
		description = "가입 전에 이메일로 6자리 인증번호를 보냅니다(10분 유효). 같은 이메일은 60초가 지나야 다시 받을 수 있고 "
			+ "1시간에 5번까지입니다. 새로 받으면 이전 번호는 쓸 수 없습니다.")
	@ApiResponse(responseCode = "204", description = "발송 요청 완료 (메일은 비동기로 발송)")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: 이메일 형식 오류")
	@ApiResponse(responseCode = "409", description = "EMAIL_ALREADY_EXISTS(이미 가입된 이메일) 또는 "
		+ "ACCOUNT_PENDING_DELETION(탈퇴 유예 중인 이메일, 복구 안내)")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS: 재발송 간격·시간당 횟수 또는 IP 시도 횟수 초과 (Retry-After 헤더)")
	@PostMapping("/verify-email/code")
	public ResponseEntity<Void> sendVerificationCode(@Valid @RequestBody EmailVerificationCodeRequest request,
		HttpServletRequest http) {
		signupVerification.sendCode(request.email(), http.getRemoteAddr());
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "가입 이메일 인증번호 확인",
		description = "메일로 받은 인증번호가 맞으면 가입용 인증 토큰(verificationToken)을 줍니다. 이 토큰을 회원가입 요청에 "
			+ "그대로 실어 보내야 가입됩니다(expiresInSeconds 동안 유효, 기본 30분). 번호는 확인과 함께 소모되고, "
			+ "5번 틀리면 그 번호는 쓸 수 없어 새로 받아야 합니다.")
	@ApiResponse(responseCode = "200", description = "인증 완료",
		content = @Content(schema = @Schema(implementation = VerifyEmailResponse.class)))
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: 요청 값 오류 / EMAIL_CODE_INVALID: 인증번호가 틀림·만료·없음")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS: 같은 IP의 시도 횟수 초과 (Retry-After 헤더)")
	@PostMapping("/verify-email")
	public VerifyEmailResponse verifyEmail(@Valid @RequestBody VerifyEmailRequest request, HttpServletRequest http) {
		SignupVerificationService.VerifiedEmail verified =
			signupVerification.verify(request.email(), request.code(), http.getRemoteAddr());
		return new VerifyEmailResponse(verified.token(), verified.expiresInSeconds());
	}

	@Operation(summary = "이메일 회원가입",
		description = "Access Token은 본문으로, Refresh Token은 HttpOnly 쿠키(Set-Cookie)로 내려갑니다. "
			+ "본문의 user.onboardingCompleted는 가입 직후라 항상 false입니다. "
			+ "비밀번호는 8~72자이며 영문 대문자·소문자·숫자·특수문자를 각각 1개 이상 포함해야 합니다. "
			+ "먼저 이메일 인증(POST /auth/verify-email)을 마치고 받은 verificationToken을 함께 보내야 합니다.")
	@ApiResponse(responseCode = "201", description = "가입 성공")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: 요청 값 오류(비밀번호 규칙, 비밀번호 확인 불일치, 닉네임 규칙 등) / "
		+ "EMAIL_VERIFICATION_REQUIRED: 이메일 인증 토큰이 없음·만료·위조·가입 이메일과 다름")
	@ApiResponse(responseCode = "409", description = "EMAIL_ALREADY_EXISTS(이미 가입된 이메일), NICKNAME_ALREADY_EXISTS(이미 사용 중인 닉네임) "
		+ "또는 ACCOUNT_PENDING_DELETION(탈퇴 유예 중인 이메일)")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS: 같은 IP의 시도 횟수 초과 (Retry-After 헤더)")
	@PostMapping("/signup")
	public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest request, HttpServletRequest http) {
		return withRefreshCookie(HttpStatus.CREATED, authService.signup(request, http.getRemoteAddr()));
	}

	@Operation(summary = "닉네임 중복 확인",
		description = "가입 화면에서 닉네임을 쓸 수 있는지 확인합니다. 활성 계정 안에서 대소문자 구분 없이 유일해야 하고 "
			+ "(Kim과 kim은 같은 닉네임), 탈퇴한 계정의 닉네임은 다시 쓸 수 있습니다. "
			+ "결과는 참고용이라 확인한 뒤 가입 전에 다른 사람이 먼저 가져가면 가입이 409 NICKNAME_ALREADY_EXISTS로 실패합니다.")
	@ApiResponse(responseCode = "200", description = "확인 완료 (available: true면 사용 가능)",
		content = @Content(schema = @Schema(implementation = NicknameCheckResponse.class)))
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: 닉네임 형식 오류(2~20자, 한글·영문·숫자·밑줄)")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS: 같은 IP 분당 20회 초과 (로그인·가입과 합산, Retry-After 헤더)")
	@GetMapping("/nickname/check")
	public NicknameCheckResponse checkNickname(@RequestParam(required = false) String nickname,
		HttpServletRequest http) {
		return new NicknameCheckResponse(authService.isNicknameAvailable(nickname, http.getRemoteAddr()));
	}

	@Operation(summary = "이메일 로그인",
		description = "Access Token은 본문으로, Refresh Token은 HttpOnly 쿠키로 내려갑니다. "
			+ "본문의 user.onboardingCompleted로 온보딩 화면으로 보낼지 바로 판단할 수 있습니다(로그인 시점의 값이며, "
			+ "새로고침 후에는 GET /users/me로 다시 받습니다). "
			+ "다른 기기에서 로그인되어 있었다면 그 기기는 로그아웃됩니다.")
	@ApiResponse(responseCode = "200", description = "로그인 성공")
	@ApiResponse(responseCode = "401", description = "INVALID_CREDENTIALS: 이메일 없음 또는 비밀번호 불일치")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS: 연속 실패(5회) 또는 IP 시도 초과 (Retry-After 헤더)")
	@PostMapping("/login")
	public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
		return withRefreshCookie(HttpStatus.OK, authService.login(request, http.getRemoteAddr()));
	}

	@Operation(summary = "Access Token 갱신",
		description = "쿠키의 Refresh Token으로 새 Access Token을 발급하고, Refresh Token도 새로 교체(Rotation)합니다. "
			+ "실패하면 쿠키도 함께 만료(삭제)시킵니다.")
	@ApiResponse(responseCode = "200", description = "갱신 성공",
		content = @Content(schema = @Schema(implementation = TokenResponse.class)))
	@ApiResponse(responseCode = "401", description = "TOKEN_EXPIRED 또는 TOKEN_INVALID (쿠키가 삭제됩니다)",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping("/token/refresh")
	public ResponseEntity<?> refresh(
		@CookieValue(name = RefreshCookieFactory.NAME, required = false) String refreshToken) {
		try {
			AuthResult result = authService.refresh(refreshToken);
			return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, cookieFactory.create(result.refreshToken()).toString())
				.body(new TokenResponse(result.accessToken()));
		} catch (ApiException e) {
			// 쓸모없어진 쿠키를 브라우저가 계속 보내지 않도록 같이 만료시킨다
			return ResponseEntity.status(e.getErrorCode().getStatus())
				.header(HttpHeaders.SET_COOKIE, cookieFactory.expire().toString())
				.body(ErrorResponse.of(e.getErrorCode(), e.getMessage()));
		}
	}

	@Operation(summary = "로그아웃", description = "서버의 Refresh Token을 삭제하고 쿠키를 만료시킵니다. 이미 로그아웃된 상태여도 200입니다.")
	@ApiResponse(responseCode = "200", description = "로그아웃 완료")
	@PostMapping("/logout")
	public ResponseEntity<Void> logout(
		@CookieValue(name = RefreshCookieFactory.NAME, required = false) String refreshToken) {
		authService.logout(refreshToken);
		return ResponseEntity.ok()
			.header(HttpHeaders.SET_COOKIE, cookieFactory.expire().toString())
			.build();
	}

	@Operation(summary = "비밀번호 재설정 메일 요청",
		description = "이메일 로그인 계정이면 재설정 링크가 담긴 메일을 보냅니다(링크 30분 유효, 1회용). "
			+ "**가입된 이메일인지와 상관없이 항상 같은 200 응답**을 주므로, 화면에는 \"가입된 이메일이라면 안내 메일을 보냈습니다\"처럼 안내하세요. "
			+ "소셜 로그인으로만 가입한 계정에는 메일을 보내지 않습니다. 같은 이메일은 1시간에 3회까지 요청할 수 있습니다.")
	@ApiResponse(responseCode = "200", description = "요청 접수 (메일 발송 여부는 알려주지 않음)")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: 이메일 형식 오류")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS: 같은 이메일 1시간 3회 또는 같은 IP 분당 20회 초과 (Retry-After 헤더)")
	@PostMapping("/password/forgot")
	public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request,
		HttpServletRequest http) {
		passwordResetService.requestReset(request, http.getRemoteAddr());
		return ResponseEntity.ok().build();
	}

	@Operation(summary = "계정 복구 인증번호 받기",
		description = "탈퇴 처리 중(30일 유예)인 소셜 계정을 복구할 때 이메일로 6자리 인증번호를 보냅니다(10분 유효). "
			+ "가입·탈퇴 여부를 알려주지 않기 위해 결과와 상관없이 항상 204입니다(유예 중인 비밀번호 없는 계정일 때만 실제 발송). "
			+ "비밀번호로 가입한 계정은 인증번호 없이 비밀번호로 복구합니다.")
	@ApiResponse(responseCode = "204", description = "요청 접수")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS(IP당 분당 20회 초과)")
	@PostMapping("/account/restore/code")
	public ResponseEntity<Void> sendRestoreCode(@Valid @RequestBody RestoreCodeRequest request,
		HttpServletRequest http) {
		restoreService.sendRestoreCode(request, http.getRemoteAddr());
		return ResponseEntity.noContent().build();
	}

	@Operation(summary = "탈퇴 처리 중인 계정 복구",
		description = "로그인(또는 소셜 로그인)에서 ACCOUNT_PENDING_DELETION을 받은 계정을 30일 안에 복구하고 바로 로그인시킵니다. "
			+ "비밀번호로 가입한 계정은 {email, password}, 소셜 계정은 {email, code}(메일로 받은 인증번호)를 보냅니다. "
			+ "응답은 로그인과 같습니다(Access Token + Refresh 쿠키). 유예 중에 다른 사람이 같은 닉네임을 쓰게 됐으면 "
			+ "뒤에 숫자를 붙인 닉네임으로 복구됩니다.")
	@ApiResponse(responseCode = "200", description = "복구 및 로그인 성공")
	@ApiResponse(responseCode = "400", description = "EMAIL_CODE_INVALID(인증번호 오답·만료), VALIDATION_ERROR(비밀번호·인증번호 둘 다 없음)")
	@ApiResponse(responseCode = "401", description = "INVALID_CREDENTIALS(유예 중인 계정이 없거나 비밀번호 불일치)")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS(로그인과 같은 시도 제한)")
	@PostMapping("/account/restore")
	public ResponseEntity<AuthResponse> restoreAccount(@Valid @RequestBody RestoreAccountRequest request,
		HttpServletRequest http) {
		return withRefreshCookie(HttpStatus.OK, restoreService.restore(request, http.getRemoteAddr()));
	}

	@Operation(summary = "비밀번호 재설정",
		description = "메일 링크의 token으로 새 비밀번호를 설정합니다. 성공하면 모든 기기에서 로그아웃되므로 새 비밀번호로 다시 로그인해야 합니다. "
			+ "비밀번호 규칙은 가입과 같습니다.")
	@ApiResponse(responseCode = "200", description = "비밀번호 변경 완료")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR(비밀번호 규칙, 확인 불일치) 또는 INVALID_RESET_TOKEN(만료, 이미 사용, 없는 토큰)")
	@ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS: 같은 IP 분당 20회 초과")
	@PostMapping("/password/reset")
	public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
		HttpServletRequest http) {
		passwordResetService.resetPassword(request, http.getRemoteAddr());
		return ResponseEntity.ok().build();
	}

	private ResponseEntity<AuthResponse> withRefreshCookie(HttpStatus status, AuthResult result) {
		return ResponseEntity.status(status)
			.header(HttpHeaders.SET_COOKIE, cookieFactory.create(result.refreshToken()).toString())
			.body(new AuthResponse(result.accessToken(), result.user()));
	}
}
