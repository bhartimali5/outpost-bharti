package com.thub.outpost.mentor.repository;

import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorStatus;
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
}
