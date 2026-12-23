package com.thub.outpost.partner.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.common.PageResponse;
import com.thub.outpost.partner.dto.PartnerRequest;
import com.thub.outpost.partner.dto.PartnerResponse;
import com.thub.outpost.partner.service.PartnerAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** Admin endpoints for partners (OP-028). Admin only: the URL rule in SecurityConfig and @PreAuthorize both apply. */
@RestController
@RequestMapping("/api/v1/admin/partners")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = OpenApiConfig.ADMIN_PARTNERS)
public class AdminPartnerController {

    private final PartnerAdminService service;

    public AdminPartnerController(PartnerAdminService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Create a partner (not featured)")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(responseCode = "400", description = "Invalid field")
    @ApiResponse(responseCode = "409", description = "PARTNER_NAME_TAKEN")
    public ResponseEntity<PartnerResponse> create(@Valid @RequestBody PartnerRequest request) {
        PartnerResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @Operation(summary = "List partners (sort by name, sortOrder or createdAt)")
    @ApiResponse(responseCode = "200", description = "A page of partners")
    public PageResponse<PartnerResponse> list(
            @ParameterObject @PageableDefault(size = 20, sort = {"sortOrder", "name"}, direction = Sort.Direction.ASC)
            Pageable pageable) {
        return service.list(pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one partner")
    @ApiResponse(responseCode = "404", description = "PARTNER_NOT_FOUND")
    public PartnerResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a partner's content (does not change featured)")
    @ApiResponse(responseCode = "409", description = "PARTNER_NAME_TAKEN")
    public PartnerResponse update(@PathVariable UUID id, @Valid @RequestBody PartnerRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/feature")
    @Operation(summary = "Feature a partner")
    public PartnerResponse feature(@PathVariable UUID id) {
        return service.feature(id);
    }

    @PostMapping("/{id}/unfeature")
    @Operation(summary = "Unfeature a partner")
    public PartnerResponse unfeature(@PathVariable UUID id) {
        return service.unfeature(id);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a partner (409 if it has offers)")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "409", description = "PARTNER_HAS_OFFERS")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
