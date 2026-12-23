package com.thub.outpost.offer.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.common.PageResponse;
import com.thub.outpost.offer.dto.OfferRequest;
import com.thub.outpost.offer.dto.OfferResponse;
import com.thub.outpost.offer.service.OfferAdminService;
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

/** Admin endpoints for offers (OP-029). Admin only: the URL rule in SecurityConfig and @PreAuthorize both apply. */
@RestController
@RequestMapping("/api/v1/admin/offers")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = OpenApiConfig.ADMIN_OFFERS)
public class AdminOfferController {

    private final OfferAdminService service;

    public AdminOfferController(OfferAdminService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Create an offer under a partner (as a draft)")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(responseCode = "400", description = "Invalid field or unknown partnerId")
    public ResponseEntity<OfferResponse> create(@Valid @RequestBody OfferRequest request) {
        OfferResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @Operation(summary = "List offers, optionally by partnerId and published")
    @ApiResponse(responseCode = "200", description = "A page of offers")
    public PageResponse<OfferResponse> list(
            @RequestParam(required = false) UUID partnerId,
            @RequestParam(required = false) Boolean published,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return service.list(partnerId, published, pageable);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one offer")
    @ApiResponse(responseCode = "404", description = "OFFER_NOT_FOUND")
    public OfferResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace an offer's content (does not change published)")
    public OfferResponse update(@PathVariable UUID id, @Valid @RequestBody OfferRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/publish")
    @Operation(summary = "Publish an offer")
    public OfferResponse publish(@PathVariable UUID id) {
        return service.publish(id);
    }

    @PostMapping("/{id}/unpublish")
    @Operation(summary = "Unpublish an offer (back to draft)")
    public OfferResponse unpublish(@PathVariable UUID id) {
        return service.unpublish(id);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an offer")
    @ApiResponse(responseCode = "204", description = "Deleted")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
