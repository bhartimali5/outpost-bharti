package com.thub.outpost.lookup.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.lookup.dto.LookupItem;
import com.thub.outpost.lookup.service.LookupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The dropdown values for the onboarding form and the grant filters. Public: no token needed, so the form can be
 * shown before anyone signs in. The answers are small, fixed lists, so they are plain arrays, not paged.
 */
@RestController
@RequestMapping("/api/v1/lookups")
@Tag(name = OpenApiConfig.LOOKUPS)
@SecurityRequirements // empty: overrides the global bearer requirement, so Swagger shows no lock here
public class LookupController {

    private final LookupService lookups;

    public LookupController(LookupService lookups) {
        this.lookups = lookups;
    }

    @GetMapping("/stages")
    @Operation(summary = "Startup stages for the dropdown",
            description = "Active stages in the order T-Hub set. Use an id as stageId in onboarding and in the "
                    + "grant filters.")
    @ApiResponse(responseCode = "200", description = "Active stages, in dropdown order.")
    public List<LookupItem> stages() {
        return lookups.stages();
    }

    @GetMapping("/sectors")
    @Operation(summary = "Sectors for the dropdown",
            description = "Active sectors in the order T-Hub set. Use an id as sectorId in onboarding and in the "
                    + "grant filters.")
    @ApiResponse(responseCode = "200", description = "Active sectors, in dropdown order.")
    public List<LookupItem> sectors() {
        return lookups.sectors();
    }
}
