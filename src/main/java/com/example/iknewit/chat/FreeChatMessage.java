package com.example.iknewit.chat;

import com.example.iknewit.answer.ChatRole;
import com.example.iknewit.common.BaseCreatedEntity;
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

/**
 * 자유 채팅(답변 맥락이 없는 AI 채팅)의 메시지. 사용자당 대화가 하나로 이어진다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "free_chat_messages")
public class FreeChatMessage extends BaseCreatedEntity {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	// JOIN 없이 소유자를 아는 직접 참조(자유 채팅은 답변이 없어서 사용자에게 바로 붙는다)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "user_id", nullable = false, length = 26)
	private String userId;

	@Enumerated(EnumType.STRING)
	@JdbcType(PostgreSQLEnumJdbcType.class)
	@Column(nullable = false, columnDefinition = "chat_role")
	private ChatRole role;

	@Column(nullable = false, columnDefinition = "text")
	private String content;

	@Builder
	private FreeChatMessage(String userId, ChatRole role, String content) {
		this.userId = userId;
		this.role = role;
		this.content = content;
	}
}
