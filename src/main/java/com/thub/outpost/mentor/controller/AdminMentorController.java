package com.thub.outpost.mentor.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.common.PageResponse;
import com.thub.outpost.mentor.dto.AdminMentorResponse;
import com.thub.outpost.mentor.dto.AdminMentorUpdateRequest;
import com.thub.outpost.mentor.dto.RejectRequest;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.service.MentorAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.thub.outpost.founder.security.AuthenticatedFounder;

/** Admin endpoints for mentors (OP-041). Admin only: the URL rule and @PreAuthorize both apply. */
@RestController
@RequestMapping("/api/v1/admin/mentors")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = OpenApiConfig.ADMIN_MENTORS)
public class AdminMentorController {

    private final MentorAdminService service;

    public AdminMentorController(MentorAdminService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List mentors, optionally by status (PENDING, APPROVED, REJECTED, SEEDED)")
    @ApiResponse(responseCode = "200", description = "A page of mentors")
    public PageResponse<AdminMentorResponse> list(
            @RequestParam(required = false) MentorStatus status,
            @ParameterObject @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
        return service.list(status, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one mentor")
    @ApiResponse(responseCode = "404", description = "MENTOR_NOT_FOUND")
    public AdminMentorResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a PENDING mentor (409 for any other status)")
    @ApiResponse(responseCode = "409", description = "INVALID_TRANSITION")
    public AdminMentorResponse approve(@PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder admin) {
        return service.approve(id, admin.id());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a PENDING mentor with a reason (409 for any other status)")
    @ApiResponse(responseCode = "409", description = "INVALID_TRANSITION")
    public AdminMentorResponse reject(@PathVariable UUID id,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder admin,
            @Valid @RequestBody RejectRequest request) {
        return service.reject(id, admin.id(), request.reason());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a mentor's content (does not change status or published)")
    public AdminMentorResponse update(@PathVariable UUID id, @Valid @RequestBody AdminMentorUpdateRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Soft-delete: unpublish and timestamp the deletion, row is kept for audit")
    @ApiResponse(responseCode = "200", description = "The mentor, now unpublished with deletedAt set")
    public AdminMentorResponse delete(@PathVariable UUID id) {
        return service.softDelete(id);
    }
}
