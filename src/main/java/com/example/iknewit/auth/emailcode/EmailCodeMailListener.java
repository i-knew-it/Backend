package com.example.iknewit.auth.emailcode;

import com.example.iknewit.common.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** 확인 코드 메일 발송(비밀번호 재설정 메일과 같은 방식: 커밋 뒤 비동기, 실패해도 요청에는 영향 없음). */
@Component
public class EmailCodeMailListener {

	private static final Logger log = LoggerFactory.getLogger(EmailCodeMailListener.class);

	private final JavaMailSender mailSender;
	private final AppProperties appProperties;

	public EmailCodeMailListener(JavaMailSender mailSender, AppProperties appProperties) {
		this.mailSender = mailSender;
		this.appProperties = appProperties;
	}

	@Async
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onRequested(EmailCodeRequested event) {
		try {
			mailSender.send(buildMessage(event));
		} catch (RuntimeException e) {
			// 이메일 주소와 코드가 로그에 남지 않도록 예외 메시지는 찍지 않고 종류만 기록
			log.warn("확인 코드 메일 발송 실패: purpose={}, error={}", event.purpose(), e.getClass().getSimpleName());
		}
	}

	SimpleMailMessage buildMessage(EmailCodeRequested event) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(appProperties.mailFrom());
		message.setTo(event.email());
		// 제목에 "인증번호"를 붙인다. "회원 탈퇴"만 있으면 탈퇴가 이미 됐다는 통보로 읽힌다
		message.setSubject("[아는 줄 알았어] " + title(event.purpose()) + " 인증번호");
		message.setText("""
			안녕하세요. 아는 줄 알았어입니다.

			%s 인증번호는 아래와 같습니다. 10분 동안만 유효합니다.

			%s

			%s
			""".formatted(title(event.purpose()), event.code(), notice(event.purpose())));
		return message;
	}

	private static String title(EmailCodePurpose purpose) {
		return switch (purpose) {
			case SIGNUP -> "회원가입";
			case ACCOUNT_DELETE -> "회원 탈퇴";
			case ACCOUNT_RESTORE -> "계정 복구";
		};
	}

	private static String notice(EmailCodePurpose purpose) {
		return switch (purpose) {
			case SIGNUP -> "가입을 요청하지 않았다면 이 메일을 무시하셔도 됩니다.";
			// 탈퇴 인증번호는 비밀번호가 없는 소셜 계정에만 간다(비밀번호 계정은 비밀번호로 확인)
			case ACCOUNT_DELETE -> "탈퇴를 요청하지 않았다면 이 메일을 무시하고 로그인에 쓰는 구글·카카오 계정의 보안을 확인해주세요. 인증번호를 입력하지 않으면 탈퇴되지 않습니다.";
			case ACCOUNT_RESTORE -> "복구를 요청하지 않았다면 이 메일을 무시하셔도 됩니다. 계정은 탈퇴 처리 상태로 남습니다.";
		};
	}
}
