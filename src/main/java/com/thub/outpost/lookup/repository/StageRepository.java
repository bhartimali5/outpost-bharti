package com.thub.outpost.lookup.repository;

import com.thub.outpost.lookup.entity.Stage;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StageRepository extends JpaRepository<Stage, UUID> {

    /** The dropdown: active values only, in the order T-Hub set (sort_order), then by name. */
    List<Stage> findByActiveTrueOrderBySortOrderAscNameAsc();

    /** Every value, active or not, in dropdown order: the admin view. */
    List<Stage> findAllByOrderBySortOrderAscNameAsc();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

    /** The highest sort_order in use, so a new value can go last. */
    @Query("select max(x.sortOrder) from Stage x")
    Optional<Integer> findMaxSortOrder();
}
