package com.thub.outpost.founder.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.dto.IdentityResponse;
import com.thub.outpost.founder.dto.ProfilePatch;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.FounderIdentity;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import java.util.ArrayList;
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
    private final StageRepository stages;
    private final SectorRepository sectors;

    public FounderProfileService(FounderRepository founders, StageRepository stages, SectorRepository sectors) {
        this.founders = founders;
        this.stages = stages;
        this.sectors = sectors;
    }

    /**
     * Changes only the fields present in the body (PATCH). Everything is validated before anything is changed, so a
     * request with one bad field changes nothing. The email is not editable (see {@link ProfilePatch}).
     *
     * @throws ValidationException (400) a bad value, an unknown field, or a stage or sector that does not exist or
     *                             is deactivated
     */
    @Transactional
    public FounderResponse update(UUID founderId, JsonNode body) {
        ProfilePatch patch = ProfilePatch.parse(body);
        Founder founder = founders.findById(founderId).orElseThrow(() -> new NotFoundException("Founder", founderId));

        List<FieldIssue> problems = new ArrayList<>();
        Stage stage = null;
        if (patch.stageId() != null) {
            stage = stages.findById(patch.stageId()).filter(Stage::isActive).orElse(null);
            if (stage == null) {
                problems.add(new FieldIssue("stageId", "unknown stage id: " + patch.stageId()));
            }
        }
        Sector sector = null;
        if (patch.sectorId() != null) {
            sector = sectors.findById(patch.sectorId()).filter(Sector::isActive).orElse(null);
            if (sector == null) {
                problems.add(new FieldIssue("sectorId", "unknown sector id: " + patch.sectorId()));
            }
        }
        if (!problems.isEmpty()) {
            throw new ValidationException("VALIDATION_FAILED", "Validation failed", problems);
        }

        if (patch.founderName() != null) {
            founder.setFounderName(patch.founderName());
        }
        if (patch.startupName() != null) {
            founder.setStartupName(patch.startupName());
        }
        if (patch.city() != null) {
            founder.setCity(patch.city());
        }
        if (patch.websiteGiven()) {
            founder.setWebsite(patch.website());
        }
        if (stage != null) {
            founder.setStage(stage);
        }
        if (sector != null) {
            founder.setSector(sector);
        }
        founders.flush(); // the CHECK on onboarded profiles runs here, not later at commit
        return FounderResponse.from(founder);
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
