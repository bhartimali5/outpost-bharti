package com.thub.outpost.grant.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.common.PageResponse;
import com.thub.outpost.grant.dto.GrantCardResponse;
import com.thub.outpost.grant.dto.GrantDetailResponse;
import com.thub.outpost.grant.dto.GrantFilter;
import com.thub.outpost.grant.service.GrantQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Founder-facing grants. Requires a signed-in user (login arrives with OP-017).
 * Founders only ever see published grants; drafts do not exist as far as this API is concerned.
 */
@RestController
@RequestMapping("/api/v1/grants")
@Tag(name = OpenApiConfig.GRANTS)
public class GrantController {

    private final GrantQueryService service;

    public GrantController(GrantQueryService service) {
        this.service = service;
    }

    /**
     * {@code @ParameterObject} tells springdoc to show each field of the filter record and each paging value as
     * its own query parameter in Swagger UI (otherwise they appear as one opaque object).
     * The default sort is deadline (soonest first, rolling grants last), then name.
     */
    @GetMapping
    @Operation(summary = "Browse published grants (filters optional, max 50 per page)")
    // The empty-state contract, stated where clients read it: no matches is a normal, successful answer.
    @ApiResponse(responseCode = "200", description = "A page of grants; empty is 200 with content [], never a 404")
    @ApiResponse(responseCode = "400", description = "Invalid filter, size or sort",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public PageResponse<GrantCardResponse> list(
            @ParameterObject GrantFilter filter,
            @ParameterObject @PageableDefault(size = 20, sort = {"deadline", "name"}) Pageable pageable) {
        return service.list(filter, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "One published grant")
    @ApiResponse(responseCode = "200", description = "The grant")
    @ApiResponse(responseCode = "404", description = "GRANT_NOT_FOUND (also for drafts)",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "400", description = "Invalid UUID",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public GrantDetailResponse get(@PathVariable UUID id) {
        return service.get(id);
    }
}
