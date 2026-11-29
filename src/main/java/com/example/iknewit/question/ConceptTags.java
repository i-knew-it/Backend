package com.example.iknewit.question;

import java.util.Set;

// 서비스가 지원하는 분야 태그. questions.concept_tag, user_levels.concept_tag에 들어가는 값이다.
// C++은 식별자로 쓰기 어려워 CppLang으로 둔다
public final class ConceptTags {

	// CS 기초, 언어, 프레임워크 순
	public static final Set<String> ALL = Set.of(
		"OS", "Network", "DB", "DataStructure", "Algorithm",
		"Java", "Python", "JavaScript", "TypeScript", "CppLang",
		"Spring", "React", "NodeJS");

	private ConceptTags() {
	}
}
