package com.example.iknewit.common;

import java.util.UUID;

/**
 * 테스트용 닉네임. 닉네임은 활성 계정 안에서 유일해야 하므로(uq_users_nickname_active) 테스트마다 고정 값을 쓰면
 * 같은 DB에 남은 다른 테스트의 사용자와 겹쳐 깨진다. 접두어 뒤에 무작위 8자를 붙여 겹치지 않게 한다
 * (닉네임 규칙 2~20자: 접두어는 12자 이하로 쓴다).
 */
public final class TestNicknames {

	private TestNicknames() {
	}

	public static String unique(String prefix) {
		return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
	}
}
