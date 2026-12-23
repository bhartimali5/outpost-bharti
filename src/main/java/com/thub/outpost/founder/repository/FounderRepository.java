package com.thub.outpost.founder.repository;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FounderRepository extends JpaRepository<Founder, UUID> {

    /**
     * WHERE email = ?. Stored emails are trimmed and lower-case, so pass {@code Founder.normalizeEmail(raw)},
     * not the raw text a user typed.
     */
    Optional<Founder> findByEmail(String email);

    /** The founder who has linked this provider account (Google "sub", ...), if any. */
    @Query("select f from Founder f join f.identities i where i.provider = :provider and i.providerSubject = :subject")
    Optional<Founder> findByIdentity(@Param("provider") IdentityProvider provider, @Param("subject") String subject);
}
