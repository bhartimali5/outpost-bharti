package com.thub.outpost.founder.repository;

import com.thub.outpost.founder.entity.RefreshToken;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Revokes this token only if it is still active, in ONE atomic UPDATE, and returns 1 if it did or 0 if it was
     * already revoked. If two requests use the same token at the same moment, the database lets exactly one of them
     * win; the other sees 0. (A read-then-write in Java could let both pass.)
     */
    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now, t.updatedAt = :now where t.id = :id and t.revokedAt is null")
    int revokeIfActive(@Param("id") UUID id, @Param("now") Instant now);

    /** Revokes every still-active token of one founder; returns how many. */
    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now, t.updatedAt = :now "
            + "where t.founder.id = :founderId and t.revokedAt is null")
    int revokeAllActiveFor(@Param("founderId") UUID founderId, @Param("now") Instant now);
}
