package com.cituccs.studyflow.Repository;

import com.cituccs.studyflow.Entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Integer> {

    Optional<PasswordResetToken> findTopByUserIDAndUsedAtIsNullOrderByCreatedAtDesc(int userID);

    List<PasswordResetToken> findByUserIDAndUsedAtIsNull(int userID);
}
