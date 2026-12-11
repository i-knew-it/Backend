package com.example.iknewit.auth.social;

import com.example.iknewit.auth.AuthResult;
import com.example.iknewit.auth.AuthService;
import com.example.iknewit.common.exception.ApiException;
import com.example.iknewit.common.exception.ErrorCode;
import com.example.iknewit.user.AccountDeletionPolicy;
import com.example.iknewit.user.Emails;
import com.example.iknewit.user.Nickname;
import com.example.iknewit.user.User;
import com.example.iknewit.user.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SocialAuthService {

	private static final int NICKNAME_ATTEMPTS = 10;

	private final UserRepository userRepository;
	private final AuthService authService;
	private final AccountDeletionPolicy deletionPolicy;

	public SocialAuthService(UserRepository userRepository, AuthService authService,
		AccountDeletionPolicy deletionPolicy) {
		this.userRepository = userRepository;
		this.authService = authService;
		this.deletionPolicy = deletionPolicy;
	}

	/**
	 * 소셜 로그인 또는 최초 가입.
	 *  - 같은 (provider, providerId) 계정이 있으면 로그인
	 *  - 없으면 신규 가입. 단, 같은 이메일의 다른 계정이 이미 있으면 자동 연동하지 않고 거절한다
	 *    (이메일만 믿고 연동하면 계정 탈취에 악용될 수 있음)
	 *  - 이메일이 인증되지 않은 소셜 계정은 거절한다
	 */
	@Transactional
	public AuthResult loginOrSignup(OAuth2UserInfo info) {
		if (isBlank(info.providerId())) {
			throw new ApiException(ErrorCode.OAUTH_FAILED);
		}
		if (isBlank(info.email()) || !info.emailVerified()) {
			throw new ApiException(ErrorCode.EMAIL_NOT_VERIFIED);
		}
		String email = Emails.normalize(info.email());

		User user = userRepository
			.findByProviderAndProviderIdAndDeletedAtIsNull(info.provider(), info.providerId())
			.orElse(null);
		if (user == null) {
			// 활성 이메일 검사를 유예 계정 조회보다 먼저 한다(이메일 가입과 같은 순서). 반대로 하면 두 조회 사이에 같은 이메일
			// 계정의 탈퇴가 커밋될 때(READ COMMITTED라 문장마다 새 스냅샷) 둘 다 그 계정을 못 보고 새 계정을 만들어,
			// 원래 계정을 복구할 수 없게 된다. 이 순서면 활성 검사를 통과한 뒤의 유예 조회가 그 탈퇴를 본다
			if (userRepository.existsByEmailAndDeletedAtIsNull(email)) {
				throw new ApiException(ErrorCode.EMAIL_ALREADY_EXISTS);
			}
			// 탈퇴 유예 중인 같은 소셜 계정이나 같은 이메일의 계정이 있으면 새로 만들지 않고 복구를 안내한다
			// (프론트에는 /login?error=ACCOUNT_PENDING_DELETION&restoreUntil=...로 간다. 복구는 메일 인증번호로 한다)
			Instant cutoff = deletionPolicy.cutoff(Instant.now());
			Optional<User> pending = userRepository
				.findFirstByProviderAndProviderIdAndDeletedAtAfterOrderByDeletedAtDesc(info.provider(), info.providerId(), cutoff)
				.or(() -> userRepository.findFirstByEmailAndDeletedAtAfterOrderByDeletedAtDesc(email, cutoff));
			if (pending.isPresent()) {
				throw deletionPolicy.pendingDeletion(pending.get());
			}
			user = User.builder()
				.email(email)
				.nickname(uniqueNickname(info.displayName()))
				.provider(info.provider())
				.providerId(info.providerId())
				.build();
			try {
				userRepository.saveAndFlush(user);
			} catch (DataIntegrityViolationException e) {
				// 동시 가입, 같은 닉네임을 동시에 고른 경우, 또는 삭제(soft delete)된 같은 소셜 계정이 남아 있는 경우
				throw new ApiException(ErrorCode.OAUTH_FAILED);
			}
		}
		// 다른 인증 작업과 같은 순서("사용자 행 → 토큰 행")로 사용자 행을 먼저 잠근다. 잠그지 않으면 같은 사용자의
		// 토큰 갱신 등과 겹칠 때 startSession의 "전체 삭제"가 그쪽이 새로 넣은 토큰을 지우지 못해 단일 디바이스 정책이 깨진다.
		// 잠금 조회가 비면 그 사이 탈퇴 처리된 계정이므로 실패시킨다
		userRepository.findByIdForUpdate(user.getId()).orElseThrow(() -> new ApiException(ErrorCode.OAUTH_FAILED));
		return authService.startSession(user);
	}

	/**
	 * 표시 이름으로 닉네임을 만든다. 이미 쓰는 닉네임이면 뒤에 4자리 숫자를 붙여 겹치지 않을 때까지 다시 뽑는다
	 * (소셜 가입은 닉네임을 고르는 화면이 없어서 거절하지 않고 자동으로 고유하게 만든다).
	 * 확인과 저장 사이에 같은 닉네임이 생기는 동시 가입은 DB 유니크 인덱스가 막고, 아래 저장 실패 처리(OAUTH_FAILED)로 이어진다.
	 */
	private String uniqueNickname(String displayName) {
		String base = Nickname.fromDisplayName(displayName);
		if (!userRepository.existsActiveByNickname(base)) {
			return base;
		}
		for (int attempt = 0; attempt < NICKNAME_ATTEMPTS; attempt++) {
			String candidate = Nickname.withRandomSuffix(base);
			if (!userRepository.existsActiveByNickname(candidate)) {
				return candidate;
			}
		}
		// 숫자 9000가지가 모두 겹치는 경우는 사실상 없다. 그래도 무한히 돌지 않도록 가입을 실패시킨다
		throw new ApiException(ErrorCode.OAUTH_FAILED);
	}

	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
