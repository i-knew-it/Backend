package com.example.iknewit.stats;

// 분야별 개수 (JPQL select new용, 중첩 record는 클래스 이름 문제로 쓰지 않는다)
public record TagCount(String conceptTag, Long count) {
}
