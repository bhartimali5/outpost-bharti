package com.thub.outpost.founder.repository;

import com.thub.outpost.founder.entity.VerificationToken;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VerificationTokenRepository extends JpaRepository<VerificationToken, UUID> {

    Optional<VerificationToken> findByTokenHash(String tokenHash);

    /** The resend rate limit: was this founder sent a token after {@code since}? ("founderId" means founder.id.) */
    boolean existsByFounderIdAndCreatedAtAfter(UUID founderId, Instant since);

    /**
     * Uses the token only if it is still unused, in ONE atomic UPDATE: returns 1 if this call used it, 0 if it had
     * already been used. Two clicks on the same link at the same moment cannot both succeed.
     */
    @Modifying
    @Query("update VerificationToken t set t.usedAt = :now, t.updatedAt = :now where t.id = :id and t.usedAt is null")
    int markUsedIfUnused(@Param("id") UUID id, @Param("now") Instant now);

    /** After a successful verification, the founder's other (older or newer) links stop working too. */
    @Modifying
    @Query("update VerificationToken t set t.usedAt = :now, t.updatedAt = :now "
            + "where t.founder.id = :founderId and t.usedAt is null")
    int markAllUnusedUsedFor(@Param("founderId") UUID founderId, @Param("now") Instant now);
}
