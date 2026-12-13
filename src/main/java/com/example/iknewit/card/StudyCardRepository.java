package com.example.iknewit.card;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyCardRepository extends JpaRepository<StudyCard, String> {

	Optional<StudyCard> findByUserIdAndQuestionId(String userId, String questionId);
}
