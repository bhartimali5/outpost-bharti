package com.thub.outpost.challenge.repository;

import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import org.springframework.data.jpa.domain.Specification;

/** The optional filters of the admin challenge list. A null argument means "filter not set". */
public final class ChallengeSpecifications {

    private ChallengeSpecifications() {
    }

    public static Specification<Challenge> hasStatus(ChallengeStatus status) {
        return status == null ? null : (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    public static Specification<Challenge> hasPublished(Boolean published) {
        return published == null ? null : (root, query, cb) -> cb.equal(root.get("published"), published);
    }
}
