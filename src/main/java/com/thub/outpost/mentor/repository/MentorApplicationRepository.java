package com.thub.outpost.mentor.repository;

import com.thub.outpost.mentor.entity.MentorApplication;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MentorApplicationRepository extends JpaRepository<MentorApplication, UUID> {

    /** True when this email has an application that nobody has decided yet. */
    boolean existsByEmailAndDecidedAtIsNull(String email);
}
