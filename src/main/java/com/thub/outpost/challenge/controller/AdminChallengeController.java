package com.thub.outpost.challenge.controller;

import com.thub.outpost.challenge.dto.ChallengeRequest;
import com.thub.outpost.challenge.dto.ChallengeResponse;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.service.ChallengeAdminService;
import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.common.PageResponse;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** Admin endpoints for corporate challenges (OP-031). Admin only: the URL rule and @PreAuthorize both apply. */
@RestController
@RequestMapping("/api/v1/admin/challenges")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = OpenApiConfig.ADMIN_CHALLENGES)
public class AdminChallengeController {

    private final ChallengeAdminService service;

    public AdminChallengeController(ChallengeAdminService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Create a challenge (as an open draft)")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(responseCode = "400", description = "Invalid field, past deadline or half a detail section")
    public ResponseEntity<ChallengeResponse> create(@Valid @RequestBody ChallengeRequest request) {
        ChallengeResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @Operation(summary = "List all challenges, optionally by status and published")
    @ApiResponse(responseCode = "200", description = "A page of challenges")
    public PageResponse<ChallengeResponse> list(
            @RequestParam(required = false) ChallengeStatus status,
            @RequestParam(required = false) Boolean published,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return service.list(status, published, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one challenge")
    @ApiResponse(responseCode = "404", description = "CHALLENGE_NOT_FOUND")
    public ChallengeResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a challenge's content (a closed challenge cannot be reopened)")
    @ApiResponse(responseCode = "409", description = "CHALLENGE_CLOSED")
    public ChallengeResponse update(@PathVariable UUID id, @Valid @RequestBody ChallengeRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/publish")
    @Operation(summary = "Publish a challenge")
    public ChallengeResponse publish(@PathVariable UUID id) {
        return service.publish(id);
    }

    @PostMapping("/{id}/unpublish")
    @Operation(summary = "Unpublish a challenge (back to draft)")
    public ChallengeResponse unpublish(@PathVariable UUID id) {
        return service.unpublish(id);
    }

    @PostMapping("/{id}/close")
    @Operation(summary = "Close a challenge now (final)")
    public ChallengeResponse close(@PathVariable UUID id) {
        return service.close(id);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a challenge")
    @ApiResponse(responseCode = "204", description = "Deleted")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
