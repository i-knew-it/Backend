package com.example.iknewit.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

// 서버가 message를 직접 내려준다 (프론트-백 협의 사항)
@Getter
public enum ErrorCode {

	VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
	EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 가입된 이메일입니다."),
	NICKNAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다."),
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
	TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "인증이 만료되었습니다. 다시 로그인해주세요."),
	TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "유효하지 않은 인증 정보입니다. 다시 로그인해주세요."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
	FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
	TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도해주세요."),
	// 자유 채팅의 일일 사용 한도(AI 호출 비용 통제). 기다리면 풀리는 TOO_MANY_REQUESTS와 달리 날짜가 바뀌어야 풀린다
	CHAT_DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘 사용할 수 있는 채팅 횟수를 모두 사용했습니다. 내일 다시 이용해주세요."),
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
	// 답변 수정: 학습을 완료한 답변은 스트릭·노트·카드가 이미 반영돼 있어 고칠 수 없다
	ANSWER_ALREADY_COMPLETED(HttpStatus.CONFLICT, "학습을 완료한 답변은 수정할 수 없습니다."),
	// 학습 노트: 내 답변이지만 노트가 없는 경우(학습 완료 전이거나 이 기능 이전에 완료)와, FAILED가 아니라 다시 만들 수 없는 경우
	NOTE_NOT_FOUND(HttpStatus.NOT_FOUND, "학습 노트가 아직 없습니다. 학습을 완료하면 노트가 만들어집니다."),
	NOTE_NOT_REGENERABLE(HttpStatus.CONFLICT, "지금은 노트를 다시 만들 수 없습니다."),
	// 꼬리 질문 대화
	CHAT_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "이 답변에서 할 수 있는 대화 횟수를 모두 사용했습니다."),
	// 같은 답변에 동시에 보낸 다른 요청이 먼저 처리된 경우. 대화를 다시 불러온 뒤 보내면 된다
	CHAT_CONFLICT(HttpStatus.CONFLICT, "다른 요청이 먼저 처리되었습니다. 대화를 새로고침한 뒤 다시 시도해주세요."),
	// AI 호출이 실패하면 아무것도 저장하지 않으므로 같은 메시지를 그대로 다시 보내면 된다
	AI_CHAT_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "AI 응답을 가져오지 못했습니다. 잠시 후 다시 시도해주세요."),
	STORAGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "지금은 이미지를 올릴 수 없습니다. 잠시 후 다시 시도해주세요."),
	// 스터디 그룹
	INVALID_INVITE_CODE(HttpStatus.BAD_REQUEST, "초대 코드가 올바르지 않습니다. 코드를 다시 확인해주세요."),
	ALREADY_GROUP_MEMBER(HttpStatus.CONFLICT, "이미 참여 중인 그룹입니다."),
	GROUP_FULL(HttpStatus.CONFLICT, "그룹 정원이 가득 찼습니다."),
	GROUP_JOIN_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "그룹은 최대 5개까지 참여할 수 있습니다."),
	GROUP_CREATE_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "그룹은 최대 3개까지 만들 수 있습니다."),
	ALREADY_POKED_TODAY(HttpStatus.CONFLICT, "오늘은 이미 이 멤버를 콕 찔렀어요. 내일 다시 찔러 주세요."),
	POKE_TARGET_ALREADY_LEARNED(HttpStatus.CONFLICT, "이 멤버는 오늘 이미 학습을 마쳤어요."),
	// 메일 확인 코드: 없음·만료·5회 초과·불일치를 구분하지 않는다
	// 가입에 이메일 인증 토큰이 없거나 만료·위조됐거나 가입 이메일과 다름(구분하지 않음, 다시 인증해야 함)
	EMAIL_VERIFICATION_REQUIRED(HttpStatus.BAD_REQUEST, "이메일 인증이 필요합니다. 인증번호를 받아 이메일을 인증해주세요."),
	EMAIL_CODE_INVALID(HttpStatus.BAD_REQUEST, "인증번호가 올바르지 않거나 만료되었습니다. 인증번호를 다시 받아주세요."),
	// 로그인한 상태에서 비밀번호로 본인을 확인할 때(탈퇴) 틀린 경우. 401이 아닌 이유: 프론트가 401을 토큰 만료로 보고
	// 갱신·로그아웃 처리하지 않도록
	INVALID_PASSWORD(HttpStatus.BAD_REQUEST, "비밀번호가 올바르지 않습니다."),
	// 탈퇴 유예(30일) 중인 계정. 메시지에 복구할 수 있는 마지막 날짜를 넣어 내려준다
	ACCOUNT_PENDING_DELETION(HttpStatus.CONFLICT, "탈퇴 처리 중인 계정입니다. 복구할 수 있습니다."),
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
