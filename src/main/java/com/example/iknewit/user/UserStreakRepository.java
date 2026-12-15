package com.example.iknewit.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserStreakRepository extends JpaRepository<UserStreak, String> {

	Optional<UserStreak> findByUserId(String userId);

	List<UserStreak> findByUserIdIn(Collection<String> userIds);
}
