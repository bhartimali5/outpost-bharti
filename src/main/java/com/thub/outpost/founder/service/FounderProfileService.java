package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.dto.IdentityResponse;
import com.thub.outpost.founder.entity.FounderIdentity;
import com.thub.outpost.founder.repository.FounderRepository;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reading (and, from OP-023/OP-024, changing) the signed-in founder's own profile. */
@Service
@Transactional(readOnly = true)
public class FounderProfileService {

    private final FounderRepository founders;

    public FounderProfileService(FounderRepository founders) {
        this.founders = founders;
    }

    /** Inside the transaction, so FounderResponse can read the lazy stage and sector. */
    public FounderResponse get(UUID founderId) {
        return founders.findById(founderId)
                .map(FounderResponse::from)
                .orElseThrow(() -> new NotFoundException("Founder", founderId));
    }

    /** The founder's sign-in methods, oldest first. Reads a lazy collection, hence the transaction. */
    public List<IdentityResponse> identities(UUID founderId) {
        return founders.findById(founderId)
                .orElseThrow(() -> new NotFoundException("Founder", founderId))
                .getIdentities().stream()
                .sorted(Comparator.comparing(FounderIdentity::getLinkedAt).thenComparing(FounderIdentity::getProvider))
                .map(IdentityResponse::from)
                .toList();
    }
}
