package com.thub.outpost.lookup.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.lookup.dto.AdminLookupResponse;
import com.thub.outpost.lookup.dto.LookupCreateRequest;
import com.thub.outpost.lookup.dto.LookupUpdateRequest;
import com.thub.outpost.lookup.entity.LookupKind;
import com.thub.outpost.lookup.service.LookupAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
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

/**
 * T-Hub edits the stage and sector dropdowns here (OP-025). {kind} is "stages" or "sectors".
 *
 * Admin only (OP-027): the filter chain requires ADMIN for /api/v1/admin/**, and @PreAuthorize repeats it here.
 */
@RestController
@RequestMapping("/api/v1/admin/lookups/{kind}")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = OpenApiConfig.ADMIN_LOOKUPS)
public class AdminLookupController {

    private final LookupAdminService service;

    public AdminLookupController(LookupAdminService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "All values including deactivated ones")
    @ApiResponse(responseCode = "200", description = "The list")
    public List<AdminLookupResponse> list(@PathVariable String kind) {
        return service.list(LookupKind.fromPath(kind));
    }

    @PostMapping
    @Operation(summary = "Add a value (goes last unless sortOrder is given)")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(responseCode = "409", description = "LOOKUP_NAME_TAKEN")
    public ResponseEntity<AdminLookupResponse> create(@PathVariable String kind,
            @Valid @RequestBody LookupCreateRequest request) {
        AdminLookupResponse created = service.create(LookupKind.fromPath(kind), request);
        return ResponseEntity.created(URI.create("/api/v1/admin/lookups/" + kind + "/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Rename, reorder or (de)activate a value")
    @ApiResponse(responseCode = "200", description = "Updated")
    @ApiResponse(responseCode = "404", description = "STAGE_NOT_FOUND or SECTOR_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "LOOKUP_NAME_TAKEN")
    public AdminLookupResponse update(@PathVariable String kind, @PathVariable UUID id,
            @Valid @RequestBody LookupUpdateRequest request) {
        return service.update(LookupKind.fromPath(kind), id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an unused value (409 if in use: deactivate it instead)")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "STAGE_NOT_FOUND or SECTOR_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "LOOKUP_IN_USE")
    public ResponseEntity<Void> delete(@PathVariable String kind, @PathVariable UUID id) {
        service.delete(LookupKind.fromPath(kind), id);
        return ResponseEntity.noContent().build();
    }
}
