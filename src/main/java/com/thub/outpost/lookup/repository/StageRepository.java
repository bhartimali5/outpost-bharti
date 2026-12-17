package com.thub.outpost.lookup.repository;

import com.thub.outpost.lookup.entity.Stage;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StageRepository extends JpaRepository<Stage, UUID> {

    /** The dropdown: active values only, in the order T-Hub set (sort_order), then by name. */
    List<Stage> findByActiveTrueOrderBySortOrderAscNameAsc();
}
