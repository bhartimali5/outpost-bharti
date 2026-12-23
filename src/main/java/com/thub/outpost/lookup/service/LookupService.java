package com.thub.outpost.lookup.service;

import com.thub.outpost.lookup.dto.LookupItem;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The values behind the stage and sector dropdowns (OP-025). Read-only: T-Hub edits them in OP-025's admin half. */
@Service
@Transactional(readOnly = true)
public class LookupService {

    private final StageRepository stages;
    private final SectorRepository sectors;

    public LookupService(StageRepository stages, SectorRepository sectors) {
        this.stages = stages;
        this.sectors = sectors;
    }

    /** Active stages in dropdown order. A deactivated stage is no longer offered, but founders who have it keep it. */
    public List<LookupItem> stages() {
        return stages.findByActiveTrueOrderBySortOrderAscNameAsc().stream().map(LookupItem::from).toList();
    }

    public List<LookupItem> sectors() {
        return sectors.findByActiveTrueOrderBySortOrderAscNameAsc().stream().map(LookupItem::from).toList();
    }
}
