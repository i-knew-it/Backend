package com.example.iknewit.common.exception;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 에러 응답은 항상 JSON으로 고정한다(Content-Type을 명시). 꼬리 질문 채팅처럼 프론트가 Accept: text/event-stream으로
 * 요청하는 API에서도 검증·권한 오류(400/403/409)를 JSON 본문으로 받을 수 있게 하기 위해서다. 명시하지 않으면
 * Accept에 맞는 변환기를 못 찾아 본문 없는 406이 나간다.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ErrorResponse> handleApiException(ApiException e) {
		ErrorCode code = e.getErrorCode();
		ResponseEntity.BodyBuilder response = ResponseEntity.status(code.getStatus()).contentType(MediaType.APPLICATION_JSON);
		if (e.getRetryAfterSeconds() != null) {
			response.header(HttpHeaders.RETRY_AFTER, String.valueOf(e.getRetryAfterSeconds()));
		}
		return response.body(ErrorResponse.of(code, e.getMessage()));
	}

	// @Valid 검증 실패: 첫 번째 필드 오류 메시지를 그대로 내려준다
	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
		String message = e.getBindingResult().getFieldErrors().stream()
			.findFirst()
			.map(error -> error.getDefaultMessage())
			.orElse(ErrorCode.VALIDATION_ERROR.getMessage());
		return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.getStatus()).contentType(MediaType.APPLICATION_JSON)
			.body(ErrorResponse.of(ErrorCode.VALIDATION_ERROR, message));
	}

	// JSON 형식 오류, 본문 없음 등
	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException e) {
		return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.getStatus()).contentType(MediaType.APPLICATION_JSON)
			.body(ErrorResponse.of(ErrorCode.VALIDATION_ERROR));
	}
}
