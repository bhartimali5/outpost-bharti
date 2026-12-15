package com.thub.outpost.founder.repository;

import com.thub.outpost.founder.entity.Founder;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FounderRepository extends JpaRepository<Founder, UUID> {

    /**
     * WHERE email = ?. Stored emails are trimmed and lower-case, so pass {@code Founder.normalizeEmail(raw)},
     * not the raw text a user typed.
     */
    Optional<Founder> findByEmail(String email);
}
