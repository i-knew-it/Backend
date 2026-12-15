package com.example.iknewit.group;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 공개 그룹 목록(최신순 키셋). 검색어·커서 조건은 있을 때만 JPQL에 붙인다
 * (`:x is null or ...`는 PostgreSQL이 null 파라미터의 타입을 정하지 못해 실패할 수 있다).
 */
@Repository
public class GroupQueryRepository {

	private final EntityManager entityManager;

	public GroupQueryRepository(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	public List<StudyGroup> findPublic(String nameKeyword, String afterId, int limit) {
		StringBuilder jpql = new StringBuilder("select g from StudyGroup g where g.visibility = :visibility");
		if (nameKeyword != null) {
			jpql.append(" and lower(g.name) like :keyword escape '\\'");
		}
		if (afterId != null) {
			jpql.append(" and g.id < :afterId");
		}
		jpql.append(" order by g.id desc");
		TypedQuery<StudyGroup> query = entityManager.createQuery(jpql.toString(), StudyGroup.class)
			.setParameter("visibility", GroupVisibility.PUBLIC)
			.setMaxResults(limit);
		if (nameKeyword != null) {
			query.setParameter("keyword", "%" + escapeLike(nameKeyword.toLowerCase()) + "%");
		}
		if (afterId != null) {
			query.setParameter("afterId", afterId);
		}
		return query.getResultList();
	}

	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}
}
