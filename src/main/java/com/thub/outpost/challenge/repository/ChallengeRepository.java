package com.thub.outpost.challenge.repository;

import com.thub.outpost.challenge.entity.Challenge;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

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

    /**
     * Closes every OPEN challenge whose deadline is before {@code today}, in ONE statement, and returns how many.
     *
     * {@code FOR UPDATE SKIP LOCKED} in the sub-select: the rows this statement is about to close are locked, and
     * any other statement running at the same moment SKIPS locked rows instead of waiting for them or handling
     * them a second time. So when two application instances run the job in the same minute, each row is closed by
     * exactly one of them, and the other does not block. (A native query: JPQL has no SKIP LOCKED.)
     *
     * The entity listener that fills updated_at does not run for a bulk update, so updated_at is set explicitly.
     * @Transactional because an UPDATE needs a transaction and the scheduled job has none of its own.
     */
    @Modifying
    @Transactional
    @Query(value = """
            UPDATE corporate_challenge
               SET status = 'CLOSED', updated_at = :now
             WHERE id IN (SELECT id FROM corporate_challenge
                           WHERE status = 'OPEN' AND deadline < :today
                           FOR UPDATE SKIP LOCKED)
            """, nativeQuery = true)
    int closeOpenWithDeadlineBefore(@Param("today") LocalDate today, @Param("now") Instant now);
}
