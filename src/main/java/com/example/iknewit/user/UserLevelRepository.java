package com.example.iknewit.user;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserLevelRepository extends JpaRepository<UserLevel, String> {

	List<UserLevel> findByUserId(String userId);

	// 설정 화면용. id(ULID)가 저장 순서라 사용자가 고른 순서대로 나온다
	List<UserLevel> findByUserIdOrderByIdAsc(String userId);
}
