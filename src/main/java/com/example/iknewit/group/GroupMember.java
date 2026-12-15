package com.example.iknewit.group;

import com.example.iknewit.common.BaseCreatedEntity;
import com.example.iknewit.common.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 그룹 멤버. created_at이 가입 시각이고 방장을 넘길 때 오래된 순서의 기준이다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "group_members")
public class GroupMember extends BaseCreatedEntity {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "group_id", nullable = false, length = 26)
	private String groupId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "user_id", nullable = false, length = 26)
	private String userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private GroupRole role;

	public GroupMember(String groupId, String userId, GroupRole role) {
		this.groupId = groupId;
		this.userId = userId;
		this.role = role;
	}

	public boolean isOwner() {
		return role == GroupRole.OWNER;
	}
}
