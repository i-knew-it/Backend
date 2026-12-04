package com.example.iknewit.answer;

/**
 * 채팅 메시지 입력의 정규화와 검사(답변 채팅과 자유 채팅 공통). AI를 부르기 전에 걸러야 해서 한곳에 둔다.
 */
public final class ChatContent {

	// 공백으로 보이거나 화면에서 비어 보이지만 Character.isWhitespace·isSpaceChar에 잡히지 않는 문자:
	// - 제로 폭 문자(ZWSP U+200B, ZWNJ U+200C, ZWJ U+200D, WORD JOINER U+2060, BOM U+FEFF)
	// - NEL(U+0085): 줄 바꿈 제어 문자라 공백으로 분류되지 않는다
	// - 한글 채움 문자(U+115F, U+1160, U+3164, U+FFA0): 글자 자리를 차지하지만 아무것도 그려지지 않아 한국어 커뮤니티에서
	//   "빈 글자"로 흔히 쓰인다
	private static final String INVISIBLE = "\u200B\u200C\u200D\u2060\uFEFF\u0085\u115F\u1160\u3164\uFFA0";

	// 사용자에게 보여 줄 오류 문구
	public static final String INVALID_CHARACTER_MESSAGE = "메시지에 사용할 수 없는 문자가 포함되어 있습니다.";

	private ChatContent() {
	}

	/**
	 * 입력 양끝의 공백을 지운다. {@link String#trim()}은 U+0020 이하만 지워서 전각 공백(U+3000), NBSP(U+00A0),
	 * 제로 폭 공백(U+200B), NEL(U+0085), 한글 채움 문자(U+3164 등) 같은 문자만 있는 메시지가 비어 있지 않은 것으로
	 * 통과한다. 그런 메시지가 AI 호출과 일일 횟수 차감까지 가지 않도록 같이 지운다. 메시지 안쪽의 내용은 건드리지 않는다
	 * (양끝만 지운다). null은 빈 문자열이다.
	 */
	public static String normalize(String raw) {
		if (raw == null) {
			return "";
		}
		int start = 0;
		int end = raw.length();
		while (start < end && isBlank(raw.charAt(start))) {
			start++;
		}
		while (end > start && isBlank(raw.charAt(end - 1))) {
			end--;
		}
		return raw.substring(start, end);
	}

	/**
	 * U+0000(NUL)이 있는지. PostgreSQL의 text 컬럼은 NUL을 저장하지 못해서, 거르지 않으면 AI 응답을 다 받은 뒤 저장에서
	 * 실패해 토큰만 쓰고 횟수만 소진된다. 스트리밍을 시작하기 전에 VALIDATION_ERROR로 거절하는 데 쓴다.
	 */
	public static boolean containsNul(String text) {
		return text != null && text.indexOf('\u0000') >= 0;
	}

	private static boolean isBlank(char c) {
		return Character.isWhitespace(c) || Character.isSpaceChar(c) || INVISIBLE.indexOf(c) >= 0;
	}
}
