package com.thub.outpost.offer.repository;

import com.thub.outpost.offer.entity.Offer;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** JpaSpecificationExecutor adds findAll(Specification, Pageable): the admin list filters are optional and combine. */
public interface OfferRepository extends JpaRepository<Offer, UUID>, JpaSpecificationExecutor<Offer> {
}
