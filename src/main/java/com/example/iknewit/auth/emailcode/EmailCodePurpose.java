package com.example.iknewit.auth.emailcode;

/** 확인 코드를 쓰는 곳. 같은 이메일이라도 목적이 다르면 코드가 따로 있다(한 목적의 코드로 다른 작업을 할 수 없다). */
public enum EmailCodePurpose {
	// 회원가입 전 이메일 인증
	SIGNUP,
	// 비밀번호가 없는 계정(소셜 가입)의 탈퇴 확인
	ACCOUNT_DELETE,
	// 비밀번호가 없는 계정(소셜 가입)의 탈퇴 유예 중 복구
	ACCOUNT_RESTORE
}
