package com.thub.outpost.challenge.controller;

import com.thub.outpost.challenge.dto.ApplyLinkResponse;
import com.thub.outpost.challenge.dto.ChallengeCardResponse;
import com.thub.outpost.challenge.dto.ChallengeDetailResponse;
import com.thub.outpost.challenge.dto.ChallengeFilter;
import com.thub.outpost.challenge.service.ChallengeQueryService;
import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The founder-facing challenge discovery page (OP-032). Needs a signed-in, onboarded founder. */
@RestController
@RequestMapping("/api/v1/challenges")
@Tag(name = OpenApiConfig.CHALLENGES)
public class ChallengeController {

    private final ChallengeQueryService service;

    public ChallengeController(ChallengeQueryService service) {
        this.service = service;
    }

    /**
     * page, size and sort are plain request parameters here, not Spring's Pageable, because sort is a keyword
     * (newest or deadline), not a field name.
     */
    @GetMapping
    @Operation(summary = "Browse published challenges, open and closed (filters optional)")
    @ApiResponse(responseCode = "200", description = "A page of challenge cards; empty is 200 with content []")
    @ApiResponse(responseCode = "400", description = "Invalid filter, sort (newest or deadline), page or size")
    public PageResponse<ChallengeCardResponse> list(
            @ParameterObject ChallengeFilter filter,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(filter, sort, page, size);
    }

    @GetMapping("/themes")
    @Operation(summary = "The themes to choose from in the theme filter")
    @ApiResponse(responseCode = "200", description = "Distinct themes of published challenges, alphabetical")
    public List<String> themes() {
        return service.themes();
    }

    @GetMapping("/{id}")
    @Operation(summary = "One published challenge (card fields plus the detail section when it has one)")
    @ApiResponse(responseCode = "200", description = "The challenge, open or closed; detail keys are absent without detail")
    @ApiResponse(responseCode = "404", description = "CHALLENGE_NOT_FOUND (also for drafts)")
    public ChallengeDetailResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    /**
     * Returns the link as JSON, not a 302 redirect. Why:
     * <ul>
     *   <li>The response can say the challenge is CLOSED, which a redirect cannot, so the frontend can show "this
     *       challenge is closed" before sending the founder away.</li>
     *   <li>The API is called with fetch/XHR and an Authorization header. A browser follows a cross-origin redirect
     *       with that kind of call only in limited ways, and the founder's token must not travel to the corporate's
     *       site. With JSON the client decides, and navigates with window.open.</li>
     *   <li>It is a plain GET with no side effects, and nothing is recorded: Outpost does not track applications.</li>
     * </ul>
     */
    @GetMapping("/{id}/apply")
    @Operation(summary = "The apply link and the challenge status (JSON, nothing is recorded)")
    @ApiResponse(responseCode = "200", description = "applyUrl and status")
    @ApiResponse(responseCode = "404", description = "CHALLENGE_NOT_FOUND (also for drafts)")
    public ApplyLinkResponse apply(@PathVariable UUID id) {
        return service.applyLink(id);
    }
}
