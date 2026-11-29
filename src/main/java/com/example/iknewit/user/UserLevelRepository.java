package com.example.iknewit.user;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserLevelRepository extends JpaRepository<UserLevel, String> {

	List<UserLevel> findByUserId(String userId);
}
