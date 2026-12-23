package com.thub.outpost.challenge.repository;

import com.thub.outpost.challenge.entity.Challenge;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** JpaSpecificationExecutor adds findAll(Specification, Pageable), used by the listing filters (OP-032). */
public interface ChallengeRepository extends JpaRepository<Challenge, UUID>, JpaSpecificationExecutor<Challenge> {
}
