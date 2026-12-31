package com.thub.outpost.mentor.repository;

import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** JpaSpecificationExecutor adds findAll(Specification, Pageable), used by the listing filters (OP-038). */
public interface MentorRepository extends JpaRepository<Mentor, UUID>, JpaSpecificationExecutor<Mentor> {

    /**
     * WHERE id = ? AND published = true AND status = ?. Founders must never see a mentor who is pending, rejected or
     * unpublished, so such a mentor is simply "not found" here: the caller cannot tell it from an id that does not exist.
     */
    Optional<Mentor> findByIdAndPublishedTrueAndStatus(UUID id, MentorStatus status);

    /** All mentors by status, ordered by name, for the admin list. */
    Page<Mentor> findByStatusOrderByNameAsc(MentorStatus status, Pageable pageable);

    /** All mentors regardless of status or published, for the admin list when no status filter is set. */
    Page<Mentor> findAllByOrderByNameAsc(Pageable pageable);
}
