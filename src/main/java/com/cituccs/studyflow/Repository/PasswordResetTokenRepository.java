package com.cituccs.studyflow.Repository;

import com.cituccs.studyflow.Entity.PasswordResetToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Integer> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PasswordResetToken> findTopByUserIDAndUsedAtIsNullOrderByCreatedAtDesc(int userID);

    List<PasswordResetToken> findByUserIDAndUsedAtIsNull(int userID);
}
