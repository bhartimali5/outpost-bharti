package com.thub.outpost.mentor.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.common.PageResponse;
import com.thub.outpost.mentor.dto.MentorCardResponse;
import com.thub.outpost.mentor.dto.MentorFilter;
import com.thub.outpost.mentor.service.MentorQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The founder-facing mentor discovery page (OP-038). Needs a signed-in, onboarded founder. */
@RestController
@RequestMapping("/api/v1/mentors")
@Tag(name = OpenApiConfig.MENTORS)
public class MentorController {

    private final MentorQueryService service;

    public MentorController(MentorQueryService service) {
        this.service = service;
    }

    /** page and size are plain request parameters, as on the challenge listing (see ChallengeController). */
    @GetMapping
    @Operation(summary = "Browse approved mentors (expertise: any of the given tags; max 50 per page)")
    @ApiResponse(responseCode = "200", description = "A page of mentor cards; empty is 200 with content []")
    @ApiResponse(responseCode = "400", description = "Invalid filter, page or size")
    public PageResponse<MentorCardResponse> list(
            @ParameterObject MentorFilter filter,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(filter, page, size);
    }
}
