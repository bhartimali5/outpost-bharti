package com.thub.outpost.lookup.service;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.lookup.dto.AdminLookupResponse;
import com.thub.outpost.lookup.dto.LookupCreateRequest;
import com.thub.outpost.lookup.dto.LookupUpdateRequest;
import com.thub.outpost.lookup.entity.LookupKind;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * T-Hub's editing of the stage and sector lists (OP-025).
 *
 * <ul>
 *   <li><b>Deactivate, don't delete.</b> A deactivated value leaves the public dropdowns, but founders and grants
 *       that already use it keep it (their foreign key still points at the row).</li>
 *   <li><b>Delete only when unused.</b> The foreign keys have no cascade, so the DATABASE refuses to delete a value
 *       that a founder or a grant uses. We catch that and answer 409 LOOKUP_IN_USE. Asking the database, instead of
 *       counting first, is also correct when two requests race.</li>
 *   <li><b>Names are unique, ignoring case</b> ("fintech" clashes with "FinTech"): 409 LOOKUP_NAME_TAKEN.</li>
 * </ul>
 */
@Service
@Transactional
public class LookupAdminService {

    private static final Logger log = LoggerFactory.getLogger(LookupAdminService.class);

    private final StageRepository stages;
    private final SectorRepository sectors;

    public LookupAdminService(StageRepository stages, SectorRepository sectors) {
        this.stages = stages;
        this.sectors = sectors;
    }

    @Transactional(readOnly = true)
    public List<AdminLookupResponse> list(LookupKind kind) {
        return switch (kind) {
            case STAGES -> stages.findAllByOrderBySortOrderAscNameAsc().stream().map(AdminLookupResponse::from).toList();
            case SECTORS -> sectors.findAllByOrderBySortOrderAscNameAsc().stream().map(AdminLookupResponse::from).toList();
        };
    }

    public AdminLookupResponse create(LookupKind kind, LookupCreateRequest request) {
        String name = request.name().trim();
        return switch (kind) {
            case STAGES -> {
                requireFreeName(stages.existsByNameIgnoreCase(name), name);
                int order = request.sortOrder() != null ? request.sortOrder() : stages.findMaxSortOrder().orElse(0) + 1;
                yield AdminLookupResponse.from(save(() -> stages.saveAndFlush(new Stage(name, order)), name));
            }
            case SECTORS -> {
                requireFreeName(sectors.existsByNameIgnoreCase(name), name);
                int order = request.sortOrder() != null ? request.sortOrder() : sectors.findMaxSortOrder().orElse(0) + 1;
                yield AdminLookupResponse.from(save(() -> sectors.saveAndFlush(new Sector(name, order)), name));
            }
        };
    }

    public AdminLookupResponse update(LookupKind kind, UUID id, LookupUpdateRequest request) {
        String name = request.name().trim();
        return switch (kind) {
            case STAGES -> {
                Stage stage = stages.findById(id).orElseThrow(() -> new NotFoundException("Stage", id));
                requireFreeName(stages.existsByNameIgnoreCaseAndIdNot(name, id), name);
                stage.update(name, request.sortOrder(), request.active());
                yield AdminLookupResponse.from(save(() -> stages.saveAndFlush(stage), name));
            }
            case SECTORS -> {
                Sector sector = sectors.findById(id).orElseThrow(() -> new NotFoundException("Sector", id));
                requireFreeName(sectors.existsByNameIgnoreCaseAndIdNot(name, id), name);
                sector.update(name, request.sortOrder(), request.active());
                yield AdminLookupResponse.from(save(() -> sectors.saveAndFlush(sector), name));
            }
        };
    }

    /** @throws ConflictException (409) LOOKUP_IN_USE when a founder or a grant still uses the value */
    public void delete(LookupKind kind, UUID id) {
        try {
            switch (kind) {
                case STAGES -> {
                    stages.delete(stages.findById(id).orElseThrow(() -> new NotFoundException("Stage", id)));
                    stages.flush();
                }
                case SECTORS -> {
                    sectors.delete(sectors.findById(id).orElseThrow(() -> new NotFoundException("Sector", id)));
                    sectors.flush();
                }
            }
            log.info("Deleted {} {}", kind, id);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("LOOKUP_IN_USE",
                    "Founders or grants still use this value. Deactivate it instead of deleting it");
        }
    }

    private static void requireFreeName(boolean taken, String name) {
        if (taken) {
            throw new ConflictException("LOOKUP_NAME_TAKEN", "\"" + name + "\" already exists");
        }
    }

    /** Runs the save inside the try so a unique-name race (two requests at once) is a 409, not a 500. */
    private static <T> T save(java.util.function.Supplier<T> save, String name) {
        try {
            return save.get();
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("LOOKUP_NAME_TAKEN", "\"" + name + "\" already exists");
        }
    }
}
