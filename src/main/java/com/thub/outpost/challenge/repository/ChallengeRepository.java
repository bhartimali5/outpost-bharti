package com.thub.outpost.challenge.repository;

import com.thub.outpost.challenge.entity.Challenge;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/** JpaSpecificationExecutor adds findAll(Specification, Pageable), used by the listing filters (OP-032). */
public interface ChallengeRepository extends JpaRepository<Challenge, UUID>, JpaSpecificationExecutor<Challenge> {

    /** The distinct themes of published challenges, alphabetical: the choices for the theme filter. */
    @Query("select distinct c.theme from Challenge c where c.published = true order by c.theme")
    List<String> findPublishedThemes();

    /**
     * WHERE id = ? AND published = true. Founders must never see drafts, so a draft is simply "not found" here: the
     * caller cannot tell it from an id that does not exist.
     */
    Optional<Challenge> findByIdAndPublishedTrue(UUID id);
}
