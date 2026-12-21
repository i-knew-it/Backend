package com.example.iknewit.ai;

import java.util.regex.Pattern;

/**
 * 프롬프트의 구분 태그(&lt;answer&gt;, &lt;user_message&gt;, &lt;chat_message&gt;)를 사용자 입력에서 지운다.
 * 사용자가 태그를 흉내 내서 구분 밖으로 빠져나가 지시문을 넣는 것을 막기 위해서다.
 */
public final class PromptTags {

	private static final Pattern TAG = Pattern.compile("</?\\s*(answer|user_message|chat_message)\\s*>",
		Pattern.CASE_INSENSITIVE);

	private PromptTags() {
	}

	/**
	 * 한 번만 지우면 "&lt;ans&lt;answer&gt;wer&gt;"처럼 조각을 겹쳐 쓴 입력에서 가운데를 지운 뒤 양옆이 이어져 태그가
	 * 다시 만들어지므로, 더 이상 지워지는 것이 없을 때까지 반복한다. 반복할 때마다 문자열이 짧아지므로 반드시 끝나고,
	 * 끝났을 때는 결과에 구분 태그가 남아 있지 않다. 꺾쇠 전체를 바꾸지 않는 이유는 면접 답변의 코드
	 * (예: List&lt;String&gt;)를 망가뜨리지 않기 위해서다.
	 */
	public static String strip(String text) {
		String current = text;
		while (true) {
			String next = TAG.matcher(current).replaceAll("");
			if (next.equals(current)) {
				return next;
			}
			current = next;
		}
	}
}
