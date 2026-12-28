package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.dto.OnboardingRequest;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The one-time onboarding step (OP-023): fills in the required profile and marks the founder onboarded. */
@Service
@Transactional
public class OnboardingService {

    private static final Logger log = LoggerFactory.getLogger(OnboardingService.class);

    private final FounderRepository founders;
    private final StageRepository stages;
    private final SectorRepository sectors;

    public OnboardingService(FounderRepository founders, StageRepository stages, SectorRepository sectors) {
        this.founders = founders;
        this.stages = stages;
        this.sectors = sectors;
    }

    /**
     * Saves the profile and sets onboarded = true, all or nothing.
     *
     * @throws ConflictException   (409) ALREADY_ONBOARDED: onboarding happens once; later changes are profile edits
     * @throws ValidationException (400) when the stage or sector does not exist or is deactivated, listing both
     */
    public FounderResponse onboard(UUID founderId, OnboardingRequest request) {
        Founder founder = founders.findById(founderId).orElseThrow(() -> new NotFoundException("Founder", founderId));
        if (founder.isOnboarded()) {
            throw new ConflictException("ALREADY_ONBOARDED",
                    "Your profile is already complete. Use the profile edit instead of onboarding again");
        }

        List<FieldIssue> problems = new ArrayList<>();
        // Deactivated values (OP-025) are not offered in the dropdown, so they cannot be chosen for a new profile.
        Stage stage = stages.findById(request.stageId()).filter(Stage::isActive).orElse(null);
        if (stage == null) {
            problems.add(new FieldIssue("stageId", "unknown stage id: " + request.stageId()));
        }
        Sector sector = sectors.findById(request.sectorId()).filter(Sector::isActive).orElse(null);
        if (sector == null) {
            problems.add(new FieldIssue("sectorId", "unknown sector id: " + request.sectorId()));
        }
        if (!problems.isEmpty()) {
            throw new ValidationException("VALIDATION_FAILED", "Validation failed", problems);
        }

        founder.setFounderName(request.founderName().trim());
        founder.setStartupName(request.startupName().trim());
        founder.setStage(stage);
        founder.setSector(sector);
        founder.setCity(request.city().trim());
        // An empty website field means "none": store NULL, not an empty string.
        founder.setWebsite(request.website() == null || request.website().isBlank() ? null : request.website().trim());
        founder.markOnboarded();
        founders.flush(); // the database also refuses onboarded = true with an incomplete profile (V3 CHECK)
        log.info("Founder {} completed onboarding", founder.getId());
        return FounderResponse.from(founder);
    }
}
