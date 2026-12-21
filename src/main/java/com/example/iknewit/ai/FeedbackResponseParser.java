package com.example.iknewit.ai;

import com.example.iknewit.answer.Judgment;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 응답 텍스트를 판정 항목으로 바꾼다. 모델이 ```json 코드 블록이나 앞뒤 설명을 붙여 보내는 경우를 벗겨 내고,
 * 형식이 맞지 않으면 {@link InvalidFeedbackResponseException}을 던진다.
 * 예외 메시지에는 응답 본문을 넣지 않는다(로그에 AI 응답이 남지 않도록).
 */
@Component
public class FeedbackResponseParser {

	// 항목이 이보다 많으면 정상 응답으로 보지 않는다
	static final int MAX_ITEMS = 20;

	private static final Pattern CODE_FENCE = Pattern.compile("^```[a-zA-Z]*\\s*(.*?)\\s*```$", Pattern.DOTALL);

	private final ObjectMapper objectMapper = JsonMapper.builder().build();

	public List<FeedbackItem> parse(String responseText) {
		if (responseText == null || responseText.isBlank()) {
			throw new InvalidFeedbackResponseException("응답이 비어 있습니다.");
		}
		JsonNode root = readJson(extractJson(responseText));
		JsonNode items = root.get("items");
		if (items == null || !items.isArray() || items.isEmpty()) {
			throw new InvalidFeedbackResponseException("items 배열이 없거나 비어 있습니다.");
		}
		if (items.size() > MAX_ITEMS) {
			throw new InvalidFeedbackResponseException("items가 너무 많습니다.");
		}
		List<FeedbackItem> result = new ArrayList<>();
		for (int i = 0; i < items.size(); i++) {
			result.add(toItem(items.get(i), i));
		}
		return result;
	}

	// 코드 블록을 벗기고, 앞뒤에 설명 문장이 붙어 있으면 첫 '{'부터 마지막 '}'까지만 취한다
	private String extractJson(String text) {
		String trimmed = text.trim();
		Matcher fence = CODE_FENCE.matcher(trimmed);
		if (fence.matches()) {
			trimmed = fence.group(1).trim();
		}
		int start = trimmed.indexOf('{');
		int end = trimmed.lastIndexOf('}');
		if (start < 0 || end < start) {
			throw new InvalidFeedbackResponseException("JSON 객체를 찾을 수 없습니다.");
		}
		return trimmed.substring(start, end + 1);
	}

	private JsonNode readJson(String json) {
		try {
			return objectMapper.readTree(json);
		} catch (JacksonException e) {
			throw new InvalidFeedbackResponseException("JSON 형식이 올바르지 않습니다.");
		}
	}

	private FeedbackItem toItem(JsonNode node, int index) {
		if (node == null || !node.isObject()) {
			throw new InvalidFeedbackResponseException("items[" + index + "]가 객체가 아닙니다.");
		}
		Judgment judgment = toJudgment(node.get("judgment"), index);
		String reason = text(node.get("reason"));
		if (reason == null || reason.isBlank()) {
			throw new InvalidFeedbackResponseException("items[" + index + "].reason이 없습니다.");
		}
		// MISSING·UNCERTAIN은 사용자 답변에 해당 부분이 없으므로 모델이 뭔가 넣었더라도 null로 정리한다
		String targetText = (judgment == Judgment.MISSING || judgment == Judgment.UNCERTAIN)
			? null : blankToNull(text(node.get("targetText")));
		return new FeedbackItem(judgment, targetText, reason.trim());
	}

	private Judgment toJudgment(JsonNode node, int index) {
		String value = text(node);
		if (value == null) {
			throw new InvalidFeedbackResponseException("items[" + index + "].judgment가 없습니다.");
		}
		try {
			return Judgment.valueOf(value.trim());
		} catch (IllegalArgumentException e) {
			throw new InvalidFeedbackResponseException("items[" + index + "].judgment 값이 올바르지 않습니다.");
		}
	}

	// 문자열 노드만 문자열로 읽는다. null·누락·다른 타입이면 null
	private String text(JsonNode node) {
		return node != null && node.isString() ? node.asString() : null;
	}

	private String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
