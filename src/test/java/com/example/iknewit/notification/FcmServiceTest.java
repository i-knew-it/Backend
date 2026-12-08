package com.example.iknewit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.iknewit.notification.FcmService.SendOutcome;
import com.example.iknewit.notification.PushSender.PushResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// DB 없이 FcmService만 검증한다(저장소와 푸시 발송기는 가짜)
class FcmServiceTest {

	private final UserFcmTokenRepository tokenRepository = mock(UserFcmTokenRepository.class);
	private final PushSender pushSender = mock(PushSender.class);
	private final FcmService service = new FcmService(tokenRepository, pushSender);

	private UserFcmToken token(String value) {
		return UserFcmToken.builder().userId("user-1").token(value).build();
	}

	@Test
	void 만료_토큰_삭제가_실패해도_이미_끝난_발송_결과를_그대로_돌려준다() {
		when(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc("user-1")).thenReturn(List.of(token("a"), token("b")));
		when(pushSender.send(any(), any())).thenReturn(new PushResult(1, 1, List.of("b")));
		when(tokenRepository.deleteByUserIdAndTokens(any(), any())).thenThrow(new IllegalStateException("DB 오류"));

		SendOutcome outcome = service.sendToUser("user-1", "제목", "본문", Map.of());

		// 예외가 밖으로 나가면 성공한 발송이 실패로 보고되어 선점이 풀리고 같은 알림이 다시 간다
		assertThat(outcome.successCount()).isEqualTo(1);
		assertThat(outcome.failureCount()).isEqualTo(1);
		assertThat(outcome.removedTokenCount()).isZero();
	}

	@Test
	void 만료_토큰은_발송한_사용자의_것만_지운다() {
		when(tokenRepository.findByUserIdOrderByUpdatedAtAscIdAsc("user-1")).thenReturn(List.of(token("a"), token("b")));
		when(pushSender.send(any(), any())).thenReturn(new PushResult(1, 1, List.of("b")));
		when(tokenRepository.deleteByUserIdAndTokens("user-1", List.of("b"))).thenReturn(1);

		SendOutcome outcome = service.sendToUser("user-1", "제목", "본문", Map.of());

		// 조회한 뒤 다른 계정으로 옮겨간 토큰까지 지우지 않도록 소유자 조건으로 지운다
		assertThat(outcome.removedTokenCount()).isEqualTo(1);
		verify(tokenRepository).deleteByUserIdAndTokens("user-1", List.of("b"));
	}
}
