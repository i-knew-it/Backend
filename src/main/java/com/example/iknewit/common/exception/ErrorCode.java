package com.example.iknewit.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

// 서버가 message를 직접 내려준다 (프론트-백 협의 사항)
@Getter
public enum ErrorCode {

	VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
	EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 가입된 이메일입니다."),
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
	TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "인증이 만료되었습니다. 다시 로그인해주세요."),
	TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "유효하지 않은 인증 정보입니다. 다시 로그인해주세요."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
	FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
	TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도해주세요."),
	// 만료·이미 사용됨·존재하지 않음을 구분하지 않는다 (토큰 추측 단서를 주지 않기 위해)
	INVALID_RESET_TOKEN(HttpStatus.BAD_REQUEST, "재설정 링크가 만료되었거나 이미 사용되었습니다. 다시 요청해주세요."),
	// 온보딩·오늘의 질문
	ONBOARDING_ALREADY_DONE(HttpStatus.CONFLICT, "이미 온보딩을 완료했습니다."),
	ONBOARDING_REQUIRED(HttpStatus.FORBIDDEN, "온보딩을 먼저 완료해주세요."),
	NO_QUESTIONS_AVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "출제할 수 있는 질문이 없습니다. 잠시 후 다시 시도해주세요."),
	// 답변 제출
	ANSWER_TOO_SHORT(HttpStatus.BAD_REQUEST, "답변은 10자 이상 입력해주세요."),
	ALREADY_ANSWERED_TODAY(HttpStatus.CONFLICT, "오늘은 이미 답변을 제출했습니다."),
	// 피드백 재시도: 상태가 FAILED가 아닌 경우와 횟수를 모두 쓴 경우를 구분한다(프론트가 버튼과 안내를 다르게 보여준다)
	FEEDBACK_NOT_RETRYABLE(HttpStatus.CONFLICT, "지금은 피드백을 다시 시도할 수 없습니다."),
	FEEDBACK_RETRY_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "피드백 재시도 횟수를 모두 사용했습니다."),
	// 학습 완료: AI 피드백을 받은 뒤에만 완료할 수 있다
	FEEDBACK_NOT_READY(HttpStatus.CONFLICT, "피드백이 아직 준비되지 않아 학습을 완료할 수 없습니다."),
	// 소셜 로그인 (프론트로 리다이렉트할 때 error 쿼리 값으로 사용)
	EMAIL_NOT_VERIFIED(HttpStatus.FORBIDDEN, "인증되지 않은 이메일 계정은 사용할 수 없습니다."),
	OAUTH_FAILED(HttpStatus.UNAUTHORIZED, "소셜 로그인에 실패했습니다. 다시 시도해주세요.");

	private final HttpStatus status;
	private final String message;

	ErrorCode(HttpStatus status, String message) {
		this.status = status;
		this.message = message;
	}
}
