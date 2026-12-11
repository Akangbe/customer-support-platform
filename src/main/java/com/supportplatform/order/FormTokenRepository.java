package com.supportplatform.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface FormTokenRepository extends JpaRepository<FormToken, UUID> {

    Optional<FormToken> findByTokenHash(String tokenHash);

    Optional<FormToken> findFirstByOrderIdOrderByCreatedAtDesc(UUID orderId);

    /** Submitting locks the token, so a double tap on "Submit" cannot submit twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM FormToken t WHERE t.tokenHash = :tokenHash")
    Optional<FormToken> lockByTokenHash(@Param("tokenHash") String tokenHash);
}
