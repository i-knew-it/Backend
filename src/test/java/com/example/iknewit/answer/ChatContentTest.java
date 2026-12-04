package com.example.iknewit.answer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChatContentTest {

	@Test
	void 양끝의_일반_공백과_탭_줄바꿈을_지운다() {
		assertThat(ChatContent.normalize("  안녕하세요  ")).isEqualTo("안녕하세요");
		assertThat(ChatContent.normalize("\t\n 안녕하세요 \r\n")).isEqualTo("안녕하세요");
	}

	@Test
	void 양끝의_유니코드_공백도_지운다() {
		// 전각 공백(U+3000), NBSP(U+00A0), 좁은 NBSP(U+202F), 줄 구분자(U+2028)
		assertThat(ChatContent.normalize("　안녕하세요　")).isEqualTo("안녕하세요");
		assertThat(ChatContent.normalize(" 안녕하세요 ")).isEqualTo("안녕하세요");
		assertThat(ChatContent.normalize(" 안녕하세요 ")).isEqualTo("안녕하세요");
	}

	@Test
	void 양끝의_제로_폭_문자도_지운다() {
		// ZWSP(U+200B), ZWNJ(U+200C), ZWJ(U+200D), WORD JOINER(U+2060), BOM(U+FEFF)
		assertThat(ChatContent.normalize("​‌안녕하세요‍⁠﻿")).isEqualTo("안녕하세요");
	}

	@Test
	void 양끝의_NEL_U0085도_지운다() {
		// NEL은 줄 바꿈 제어 문자라 Character.isWhitespace·isSpaceChar가 공백으로 보지 않는다
		assertThat(ChatContent.normalize("\u0085안녕하세요\u0085")).isEqualTo("안녕하세요");
		assertThat(ChatContent.normalize("\u0085\u0085")).isEmpty();
	}

	@Test
	void 양끝의_한글_채움_문자도_지운다() {
		// 한글 채움(U+3164), 초성 채움(U+115F), 중성 채움(U+1160), 반각 한글 채움(U+FFA0): 화면에서는 비어 보인다
		assertThat(ChatContent.normalize("ㅤᅟᅠﾠ안녕하세요ㅤ")).isEqualTo("안녕하세요");
		assertThat(ChatContent.normalize("ㅤ")).isEmpty();
		assertThat(ChatContent.normalize("ᅟᅠ ㅤﾠ")).isEmpty();
	}

	@Test
	void 메시지_안쪽의_NEL과_한글_채움_문자는_그대로_둔다() {
		assertThat(ChatContent.normalize("\u0085안\u0085녕\u0085")).isEqualTo("안\u0085녕");
		assertThat(ChatContent.normalize("ㅤ안ㅤ녕ㅤ")).isEqualTo("안ㅤ녕");
	}

	@Test
	void 공백만_있으면_빈_문자열이다() {
		assertThat(ChatContent.normalize("   ")).isEmpty();
		assertThat(ChatContent.normalize("　 ​﻿ \t\n")).isEmpty();
		assertThat(ChatContent.normalize("")).isEmpty();
		assertThat(ChatContent.normalize(null)).isEmpty();
	}

	@Test
	void 메시지_안쪽의_공백과_내용은_그대로_둔다() {
		assertThat(ChatContent.normalize("  안녕  하세요\n둘째 줄　전각 포함  ")).isEqualTo("안녕  하세요\n둘째 줄　전각 포함");
		// 코드의 꺾쇠나 기호도 건드리지 않는다
		assertThat(ChatContent.normalize(" List<String> a = new ArrayList<>(); ")).isEqualTo("List<String> a = new ArrayList<>();");
	}

	@Test
	void NUL_문자가_있는지_검사한다() {
		assertThat(ChatContent.containsNul("안녕\u0000하세요")).isTrue();
		assertThat(ChatContent.containsNul("\u0000")).isTrue();
		assertThat(ChatContent.containsNul("안녕하세요")).isFalse();
		assertThat(ChatContent.containsNul("")).isFalse();
		assertThat(ChatContent.containsNul(null)).isFalse();
	}

	@Test
	void NUL은_정규화로_사라지지_않아서_검사에_걸린다() {
		// 공백으로 취급하지 않는다: 지워 버리면 검사를 피해 저장 단계에서 실패하지 않는 대신 사용자의 입력이 조용히 바뀐다
		String normalized = ChatContent.normalize("\u0000안녕\u0000");

		assertThat(normalized).isEqualTo("\u0000안녕\u0000");
		assertThat(ChatContent.containsNul(normalized)).isTrue();
	}
}
