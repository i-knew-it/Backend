package com.example.iknewit.card;

import com.example.iknewit.card.CardQueryRepository.Position;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 카드 목록의 커서. 발급 시점의 정렬 위치(묶음, 학습 시각, 카드 id)를 base64url로 감싼 불투명 문자열이다.
 * 프론트는 의미를 해석하지 않고 nextCursor를 그대로 돌려보낸다. 조회는 항상 userId 조건으로 하므로
 * 위치 값을 바꿔 보내도 남의 카드를 볼 수 없다(자기 목록의 다른 위치부터 읽을 뿐이다).
 */
final class CardCursor {

	// base64url 문자만, 길이 상한을 둬서 디코딩 전에 거른다(NUL 등 이상한 값이 DB까지 가지 않게)
	private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{1,120}");
	private static final Pattern ULID = Pattern.compile("[0-9A-HJKMNP-TV-Z]{26}");

	private CardCursor() {
	}

	static String encode(Position position) {
		String raw = position.rank() + "|" + position.lastStudiedAt() + "|" + position.cardId();
		return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
	}

	static Optional<Position> decode(String cursor) {
		if (cursor == null || !FORMAT.matcher(cursor).matches()) {
			return Optional.empty();
		}
		try {
			String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
			String[] parts = raw.split("\\|", -1);
			if (parts.length != 3 || !parts[0].matches("[0-3]") || !ULID.matcher(parts[2]).matches()) {
				return Optional.empty();
			}
			return Optional.of(new Position(Integer.parseInt(parts[0]), Instant.parse(parts[1]), parts[2]));
		} catch (IllegalArgumentException | DateTimeParseException e) {
			return Optional.empty();
		}
	}
}
