package com.thub.outpost.mentor.repository;

import com.thub.outpost.mentor.entity.ExpertiseTag;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExpertiseTagRepository extends JpaRepository<ExpertiseTag, UUID> {

    /** Tag names are unique ignoring case, so at most one tag matches. */
    Optional<ExpertiseTag> findByNameIgnoreCase(String name);

    /**
     * Creates the tag unless one with this name (ignoring case) exists, and never fails when two requests try it at
     * the same moment: ON CONFLICT DO NOTHING lets exactly one insert win, and the other simply finds the tag
     * afterwards. A plain "look up, then save" has a gap between the two steps, and in that gap a second request
     * would hit the unique index and fail with a 500.
     */
    @Modifying
    @Query(value = "INSERT INTO expertise_tag (name) VALUES (:name) ON CONFLICT (lower(name)) DO NOTHING",
            nativeQuery = true)
    int insertIfAbsent(@Param("name") String name);
}
