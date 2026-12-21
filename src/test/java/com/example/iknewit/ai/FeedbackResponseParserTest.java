package com.example.iknewit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.iknewit.answer.Judgment;
import java.util.List;
import org.junit.jupiter.api.Test;

class FeedbackResponseParserTest {

	private final FeedbackResponseParser parser = new FeedbackResponseParser();

	private static final String VALID = """
		{"items":[
		  {"judgment":"CORRECT","targetText":"스레드는 메모리를 공유합니다","reason":"정확합니다."},
		  {"judgment":"MISSING","targetText":null,"reason":"컨텍스트 스위칭 설명이 없습니다."},
		  {"judgment":"WRONG","targetText":"프로세스는 가볍다","reason":"프로세스가 더 무겁습니다."},
		  {"judgment":"UNCERTAIN","targetText":null,"reason":"판단하기 어렵습니다."}
		]}""";

	@Test
	void 정상_응답을_순서대로_파싱한다() {
		List<FeedbackItem> items = parser.parse(VALID);

		assertThat(items).extracting(FeedbackItem::judgment)
			.containsExactly(Judgment.CORRECT, Judgment.MISSING, Judgment.WRONG, Judgment.UNCERTAIN);
		assertThat(items.get(0).targetText()).isEqualTo("스레드는 메모리를 공유합니다");
		assertThat(items.get(0).reason()).isEqualTo("정확합니다.");
		assertThat(items.get(1).targetText()).isNull();
		assertThat(items.get(2).targetText()).isEqualTo("프로세스는 가볍다");
	}

	@Test
	void json_코드블록으로_감싸도_파싱한다() {
		assertThat(parser.parse("```json\n" + VALID + "\n```")).hasSize(4);
		assertThat(parser.parse("```\n" + VALID + "\n```")).hasSize(4);
	}

	@Test
	void 앞뒤에_설명_문장이_붙어도_JSON_객체만_취한다() {
		assertThat(parser.parse("평가 결과입니다.\n" + VALID + "\n도움이 되길 바랍니다.")).hasSize(4);
	}

	@Test
	void MISSING과_UNCERTAIN의_targetText는_모델이_채워도_null로_정리한다() {
		List<FeedbackItem> items = parser.parse("""
			{"items":[{"judgment":"MISSING","targetText":"없는 내용","reason":"빠짐"},
			          {"judgment":"UNCERTAIN","targetText":"애매한 내용","reason":"보류"}]}""");

		assertThat(items).allSatisfy(item -> assertThat(item.targetText()).isNull());
	}

	@Test
	void CORRECT_WRONG의_빈_targetText는_null로_저장한다() {
		List<FeedbackItem> items = parser.parse("""
			{"items":[{"judgment":"CORRECT","targetText":"  ","reason":"맞음"},
			          {"judgment":"WRONG","reason":"틀림"}]}""");

		assertThat(items).allSatisfy(item -> assertThat(item.targetText()).isNull());
	}

	@Test
	void 형식이_틀린_응답은_예외다() {
		assertInvalid(null);
		assertInvalid("");
		assertInvalid("   ");
		assertInvalid("JSON이 아닙니다");
		assertInvalid("{\"items\": [");
		assertInvalid("{}");
		assertInvalid("{\"items\":[]}");
		assertInvalid("{\"items\":\"CORRECT\"}");
		assertInvalid("[{\"judgment\":\"CORRECT\",\"reason\":\"x\"}]");
		assertInvalid("{\"items\":[\"문자열\"]}");
	}

	@Test
	void 항목의_judgment_reason이_잘못되면_예외다() {
		// 모르는 판정 값, 소문자, 누락, 숫자
		assertInvalid("{\"items\":[{\"judgment\":\"GREAT\",\"reason\":\"x\"}]}");
		assertInvalid("{\"items\":[{\"judgment\":\"correct\",\"reason\":\"x\"}]}");
		assertInvalid("{\"items\":[{\"reason\":\"x\"}]}");
		assertInvalid("{\"items\":[{\"judgment\":1,\"reason\":\"x\"}]}");
		// reason 누락·빈 값
		assertInvalid("{\"items\":[{\"judgment\":\"CORRECT\"}]}");
		assertInvalid("{\"items\":[{\"judgment\":\"CORRECT\",\"reason\":\"  \"}]}");
		// 정상 항목 뒤의 잘못된 항목도 전체를 실패로 본다
		assertInvalid("{\"items\":[{\"judgment\":\"CORRECT\",\"reason\":\"x\"},{\"judgment\":\"???\",\"reason\":\"y\"}]}");
	}

	@Test
	void 항목이_너무_많으면_예외다() {
		StringBuilder json = new StringBuilder("{\"items\":[");
		for (int i = 0; i <= FeedbackResponseParser.MAX_ITEMS; i++) {
			json.append(i > 0 ? "," : "").append("{\"judgment\":\"UNCERTAIN\",\"reason\":\"r\"}");
		}
		json.append("]}");

		assertInvalid(json.toString());
	}

	@Test
	void 예외_메시지에_응답_본문을_넣지_않는다() {
		String secret = "비밀스러운-응답-본문";

		assertThatThrownBy(() -> parser.parse("{\"items\":[{\"judgment\":\"" + secret + "\",\"reason\":\"x\"}]}"))
			.isInstanceOf(InvalidFeedbackResponseException.class)
			.hasMessageNotContaining(secret);
		assertThatThrownBy(() -> parser.parse(secret))
			.isInstanceOf(InvalidFeedbackResponseException.class)
			.hasMessageNotContaining(secret);
	}

	private void assertInvalid(String response) {
		assertThatThrownBy(() -> parser.parse(response))
			.as("응답: %s", response)
			.isInstanceOf(InvalidFeedbackResponseException.class);
	}
}
