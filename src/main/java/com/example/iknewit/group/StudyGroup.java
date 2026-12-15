package com.example.iknewit.group;

import com.example.iknewit.common.BaseTimeEntity;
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
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 스터디 그룹. 방장은 group_members.role로 표시한다(이 테이블은 users를 참조하지 않는다). */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@DynamicUpdate
@Table(name = "study_groups")
public class StudyGroup extends BaseTimeEntity {

	@Id
	@Ulid
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 26)
	private String id;

	@Column(nullable = false, length = 30)
	private String name;

	@Column(length = 200)
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private GroupVisibility visibility;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "invite_code", nullable = false, length = 8)
	private String inviteCode;

	@Column(name = "max_members", nullable = false)
	private int maxMembers;

	@Column(length = 100)
	private String notice;

	@Column(name = "ranking_enabled", nullable = false)
	private boolean rankingEnabled;

	@Builder
	private StudyGroup(String name, String description, GroupVisibility visibility, String inviteCode, int maxMembers) {
		this.name = name;
		this.description = description;
		this.visibility = visibility;
		this.inviteCode = inviteCode;
		this.maxMembers = maxMembers;
		this.rankingEnabled = true;
	}

	public void rename(String name) {
		this.name = name;
	}

	public void changeDescription(String description) {
		this.description = description;
	}

	public void changeVisibility(GroupVisibility visibility) {
		this.visibility = visibility;
	}

	public void changeMaxMembers(int maxMembers) {
		this.maxMembers = maxMembers;
	}

	public void changeNotice(String notice) {
		this.notice = notice;
	}

	public void changeRankingEnabled(boolean rankingEnabled) {
		this.rankingEnabled = rankingEnabled;
	}

	public void changeInviteCode(String inviteCode) {
		this.inviteCode = inviteCode;
	}
}
