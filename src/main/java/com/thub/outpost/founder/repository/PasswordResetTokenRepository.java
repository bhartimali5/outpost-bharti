package com.thub.outpost.founder.repository;

import com.thub.outpost.founder.entity.PasswordResetToken;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Same queries as VerificationTokenRepository, on the password_reset_token table. */
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /** The rate limit: was this founder sent a reset token after {@code since}? */
    boolean existsByFounderIdAndCreatedAtAfter(UUID founderId, Instant since);

    /** Atomic single use: 1 if this call used the token, 0 if it was already used. */
    @Modifying
    @Query("update PasswordResetToken t set t.usedAt = :now, t.updatedAt = :now where t.id = :id and t.usedAt is null")
    int markUsedIfUnused(@Param("id") UUID id, @Param("now") Instant now);

    /** After a successful reset, the founder's other reset links stop working too. */
    @Modifying
    @Query("update PasswordResetToken t set t.usedAt = :now, t.updatedAt = :now "
            + "where t.founder.id = :founderId and t.usedAt is null")
    int markAllUnusedUsedFor(@Param("founderId") UUID founderId, @Param("now") Instant now);
}
