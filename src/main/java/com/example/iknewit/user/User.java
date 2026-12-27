package com.example.iknewit.user;

import com.example.iknewit.common.BaseSoftDeleteEntity;
import com.example.iknewit.common.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "users")
public class User extends BaseSoftDeleteEntity {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	// 소셜 전용 계정은 null 가능
	@Column(length = 255)
	private String email;

	// 소셜 계정은 null
	@Column(name = "password_hash", length = 255)
	private String passwordHash;

	// 화면에서 사용자를 부르는 이름 (중복 허용)
	@Column(nullable = false, length = 100)
	private String nickname;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(nullable = false, columnDefinition = "auth_provider")
	private AuthProvider provider;

	@Column(name = "provider_id", length = 255)
	private String providerId;

	@Column(nullable = false, length = 50)
	private String timezone;

	@Column(name = "onboarding_completed", nullable = false)
	private boolean onboardingCompleted;

	// 프로필 이미지의 저장소 key(profile-images/{userId}/{ULID}.{확장자}). 없으면 기본 이미지
	@Column(name = "profile_image_key", length = 255)
	private String profileImageKey;

	// 비밀번호 재설정 등으로 비밀번호 해시를 바꾼다 (setter 대신 도메인 메서드)
	public void changePasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}

	// 탈퇴 유예 중에 다른 사람이 같은 닉네임을 가져간 계정을 복구할 때 겹치지 않는 닉네임으로 바꾼다
	// 프로필 이미지를 바꾸거나(key) 지운다(null)
	public void changeProfileImageKey(String profileImageKey) {
		this.profileImageKey = profileImageKey;
	}

	public void changeNickname(String nickname) {
		this.nickname = nickname;
	}

	// 소셜 계정의 이메일이 제공자 쪽에서 바뀌었을 때 맞춘다(탈퇴·복구 인증번호가 이 주소로 간다)
	public void changeEmail(String email) {
		this.email = email;
	}

	// 온보딩 완료 처리. 타임존이 함께 오면 사용자 타임존을 바꾼다(null이면 유지)
	public void completeOnboarding(String timezone) {
		this.onboardingCompleted = true;
		if (timezone != null) {
			this.timezone = timezone;
		}
	}

	@Builder
	private User(String email, String passwordHash, String nickname, AuthProvider provider,
		String providerId, String timezone) {
		this.email = email;
		this.passwordHash = passwordHash;
		this.nickname = nickname;
		this.provider = provider;
		this.providerId = providerId;
		this.timezone = timezone != null ? timezone : "Asia/Seoul";
		this.onboardingCompleted = false;
	}
}
