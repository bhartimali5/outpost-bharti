package com.thub.outpost.mentor.repository;

import com.thub.outpost.mentor.entity.MentorApplication;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MentorApplicationRepository extends JpaRepository<MentorApplication, UUID> {

    /** True when this email has an application that nobody has decided yet. */
    boolean existsByEmailAndDecidedAtIsNull(String email);

    /** The pending application, if any. At most one at a time per mentor (enforced in the application flow). */
    Optional<MentorApplication> findByMentorIdAndDecidedAtIsNull(UUID mentorId);

    /** All pending applications, oldest first, for the admin queue (OP-041). */
    List<MentorApplication> findByDecidedAtIsNullOrderBySubmittedAtAsc();
}
