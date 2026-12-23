package com.thub.outpost.partner.service;

import com.thub.outpost.common.PageResponse;
import com.thub.outpost.common.PageableRules;
import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.partner.dto.PartnerRequest;
import com.thub.outpost.partner.dto.PartnerResponse;
import com.thub.outpost.partner.entity.Partner;
import com.thub.outpost.partner.repository.PartnerRepository;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * T-Hub's management of partners (OP-028).
 *
 * <ul>
 *   <li><b>Names are unique ignoring case</b>: 409 PARTNER_NAME_TAKEN. We check first for a clear message, and the
 *       unique index on lower(name) still decides when two requests race.</li>
 *   <li><b>A partner with offers cannot be deleted</b>: 409 PARTNER_HAS_OFFERS. The foreign key from the offer table
 *       (OP-029) makes the database refuse the delete, and we turn that refusal into the 409. Asking the database,
 *       instead of counting offers first, is also correct when an offer is added at the same moment.</li>
 *   <li><b>feature/unfeature</b> are separate actions, like publish/unpublish for grants: PUT never changes them.</li>
 * </ul>
 */
@Service
@Transactional
public class PartnerAdminService {

    private static final Logger log = LoggerFactory.getLogger(PartnerAdminService.class);

    /** Entity fields a client may sort the partner list by. */
    private static final Set<String> SORTABLE = Set.of("name", "sortOrder", "createdAt");

    private final PartnerRepository partners;

    public PartnerAdminService(PartnerRepository partners) {
        this.partners = partners;
    }

    /** New partners are not featured. */
    public PartnerResponse create(PartnerRequest request) {
        requireFreeName(partners.existsByNameIgnoreCase(request.name().trim()), request.name());
        Partner partner = new Partner(request.name().trim());
        partner.update(request.name().trim(), request.logoUrl(), request.website(), sortOrder(request));
        return PartnerResponse.from(save(partner));
    }

    @Transactional(readOnly = true)
    public PartnerResponse get(UUID id) {
        return PartnerResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<PartnerResponse> list(Pageable pageable) {
        return PageResponse.from(partners.findAll(PageableRules.validated(pageable, SORTABLE)), PartnerResponse::from);
    }

    /** Full replace of the content fields: a field left out is cleared. */
    public PartnerResponse update(UUID id, PartnerRequest request) {
        Partner partner = find(id);
        requireFreeName(partners.existsByNameIgnoreCaseAndIdNot(request.name().trim(), id), request.name());
        partner.update(request.name().trim(), request.logoUrl(), request.website(), sortOrder(request));
        return PartnerResponse.from(save(partner));
    }

    public PartnerResponse feature(UUID id) {
        Partner partner = find(id);
        partner.feature();
        return PartnerResponse.from(save(partner));
    }

    public PartnerResponse unfeature(UUID id) {
        Partner partner = find(id);
        partner.unfeature();
        return PartnerResponse.from(save(partner));
    }

    /** @throws ConflictException (409) PARTNER_HAS_OFFERS */
    public void delete(UUID id) {
        Partner partner = find(id);
        try {
            partners.delete(partner);
            partners.flush(); // the DELETE runs here, inside the try
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("PARTNER_HAS_OFFERS",
                    "This partner still has offers. Delete or move them first");
        }
        log.info("Deleted partner {}", id);
    }

    // ---------------------------------------------------------------------------------------------

    private Partner find(UUID id) {
        return partners.findById(id).orElseThrow(() -> new NotFoundException("Partner", id));
    }

    private static int sortOrder(PartnerRequest request) {
        return request.sortOrder() == null ? 0 : request.sortOrder();
    }

    private static void requireFreeName(boolean taken, String name) {
        if (taken) {
            throw new ConflictException("PARTNER_NAME_TAKEN", "A partner named \"" + name.trim() + "\" already exists");
        }
    }

    /** The INSERT/UPDATE runs inside the try, so a name race between two requests is a 409, not a 500. */
    private Partner save(Partner partner) {
        try {
            return partners.saveAndFlush(partner);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("PARTNER_NAME_TAKEN",
                    "A partner named \"" + partner.getName() + "\" already exists");
        }
    }
}
