package com.thub.outpost.offer.service;

import com.thub.outpost.common.PageResponse;
import com.thub.outpost.common.PageableRules;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.offer.dto.OfferRequest;
import com.thub.outpost.offer.dto.OfferResponse;
import com.thub.outpost.offer.entity.Offer;
import com.thub.outpost.offer.repository.OfferRepository;
import com.thub.outpost.offer.repository.OfferSpecifications;
import com.thub.outpost.partner.entity.Partner;
import com.thub.outpost.partner.repository.PartnerRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** T-Hub's management of offers (OP-029): create, edit, list, publish, unpublish, delete. New offers are drafts. */
@Service
@Transactional
public class OfferAdminService {

    /** Entity fields a client may sort the offer list by. */
    private static final Set<String> SORTABLE = Set.of("headline", "validUntil", "createdAt");

    private final OfferRepository offers;
    private final PartnerRepository partners;
    private final Clock clock;

    public OfferAdminService(OfferRepository offers, PartnerRepository partners, Clock clock) {
        this.offers = offers;
        this.partners = partners;
        this.clock = clock;
    }

    /** @throws ValidationException (400) when partnerId is not an existing partner */
    public OfferResponse create(OfferRequest request) {
        Partner partner = partner(request);
        Offer offer = new Offer(partner, request.headline().trim(), request.category(), request.whatYouGet().trim(),
                request.howToClaim().trim());
        apply(offer, partner, request);
        return response(offers.saveAndFlush(offer));
    }

    @Transactional(readOnly = true)
    public OfferResponse get(UUID id) {
        return response(find(id));
    }

    /** @param partnerId optional filter; @param published optional filter; both null lists everything. */
    @Transactional(readOnly = true)
    public PageResponse<OfferResponse> list(UUID partnerId, Boolean published, Pageable pageable) {
        Specification<Offer> filters = Specification.allOf(
                OfferSpecifications.hasPartner(partnerId), OfferSpecifications.hasPublished(published));
        LocalDate today = LocalDate.now(clock);
        return PageResponse.from(offers.findAll(filters, PageableRules.validated(pageable, SORTABLE)),
                offer -> OfferResponse.from(offer, today));
    }

    /** Full replace of the content fields (including which partner it belongs to). Does not change published. */
    public OfferResponse update(UUID id, OfferRequest request) {
        Offer offer = find(id);
        apply(offer, partner(request), request);
        return response(offers.saveAndFlush(offer));
    }

    public OfferResponse publish(UUID id) {
        Offer offer = find(id);
        offer.publish();
        return response(offers.saveAndFlush(offer));
    }

    public OfferResponse unpublish(UUID id) {
        Offer offer = find(id);
        offer.unpublish();
        return response(offers.saveAndFlush(offer));
    }

    public void delete(UUID id) {
        offers.delete(find(id));
    }

    // ---------------------------------------------------------------------------------------------

    private Offer find(UUID id) {
        return offers.findById(id).orElseThrow(() -> new NotFoundException("Offer", id));
    }

    private Partner partner(OfferRequest request) {
        return partners.findById(request.partnerId()).orElseThrow(() -> new ValidationException("VALIDATION_FAILED",
                "Validation failed", List.of(new FieldIssue("partnerId", "unknown partner id: " + request.partnerId()))));
    }

    private static void apply(Offer offer, Partner partner, OfferRequest request) {
        offer.update(partner, request.headline().trim(), request.category(), request.eligibilityNote(),
                request.whatYouGet().trim(), request.howToClaim().trim(), request.claimUrl(), request.claimCode(),
                request.validUntil());
    }

    private OfferResponse response(Offer offer) {
        return OfferResponse.from(offer, LocalDate.now(clock));
    }
}
