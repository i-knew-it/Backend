package com.example.iknewit.auth.jwt;

// 토큰 용도 구분. Refresh Token을 Access Token 자리에 쓰는 것을 막는다
public enum TokenType {
	ACCESS, REFRESH,
	// 가입 전 이메일 인증을 마쳤다는 증명. subject가 사용자 id가 아니라 인증한 이메일이다(로그인 토큰으로 쓸 수 없다)
	EMAIL_VERIFICATION
}
