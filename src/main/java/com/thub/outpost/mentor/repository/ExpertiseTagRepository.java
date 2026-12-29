package com.thub.outpost.mentor.repository;

import com.thub.outpost.mentor.entity.ExpertiseTag;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpertiseTagRepository extends JpaRepository<ExpertiseTag, UUID> {

    /** Tag names are unique ignoring case, so at most one tag matches. */
    Optional<ExpertiseTag> findByNameIgnoreCase(String name);
}
