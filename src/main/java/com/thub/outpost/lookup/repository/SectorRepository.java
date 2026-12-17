package com.thub.outpost.lookup.repository;

import com.thub.outpost.lookup.entity.Sector;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SectorRepository extends JpaRepository<Sector, UUID> {

    /** The dropdown: active values only, in the order T-Hub set (sort_order), then by name. */
    List<Sector> findByActiveTrueOrderBySortOrderAscNameAsc();
}
