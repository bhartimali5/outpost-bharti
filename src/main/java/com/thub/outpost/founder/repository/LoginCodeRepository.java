package com.thub.outpost.founder.repository;

import com.thub.outpost.founder.entity.LoginCode;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoginCodeRepository extends JpaRepository<LoginCode, UUID> {

    Optional<LoginCode> findByTokenHash(String tokenHash);

    /** Atomic single use: 1 if this call used the code, 0 if it was already used. */
    @Modifying
    @Query("update LoginCode c set c.usedAt = :now, c.updatedAt = :now where c.id = :id and c.usedAt is null")
    int markUsedIfUnused(@Param("id") UUID id, @Param("now") Instant now);
}
