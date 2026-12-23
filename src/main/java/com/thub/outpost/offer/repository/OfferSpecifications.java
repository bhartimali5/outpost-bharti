package com.thub.outpost.offer.repository;

import com.thub.outpost.offer.entity.Offer;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** The optional filters of the admin offer list. A null argument means "filter not set". */
public final class OfferSpecifications {

    private OfferSpecifications() {
    }

    public static Specification<Offer> hasPartner(UUID partnerId) {
        return partnerId == null ? null : (root, query, cb) -> cb.equal(root.get("partner").get("id"), partnerId);
    }

    public static Specification<Offer> hasPublished(Boolean published) {
        return published == null ? null : (root, query, cb) -> cb.equal(root.get("published"), published);
    }
}
