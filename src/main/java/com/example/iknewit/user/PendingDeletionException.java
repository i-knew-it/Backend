package com.example.iknewit.user;

import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import java.time.Instant;

/**
 * 탈퇴 유예 중인 계정(409 ACCOUNT_PENDING_DELETION). JSON 응답은 메시지에 사람이 읽는 기한을 담고, 구글 로그인 실패
 * 리다이렉트는 JSON이 없으므로 restoreUntil(UTC 시각)을 쿼리 값으로 따로 싣는다(이메일·토큰 같은 정보는 싣지 않는다).
 */
public class PendingDeletionException extends ApiException {

	private final Instant restoreUntil;

	public PendingDeletionException(String message, Instant restoreUntil) {
		super(ErrorCode.ACCOUNT_PENDING_DELETION, message);
		this.restoreUntil = restoreUntil;
	}

	public Instant getRestoreUntil() {
		return restoreUntil;
	}
}
