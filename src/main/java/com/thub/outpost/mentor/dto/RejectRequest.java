package com.thub.outpost.mentor.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/v1/admin/mentors/{id}/reject: the reason T-Hub sends to the applicant. */
public record RejectRequest(@NotBlank @Size(max = 1000) String reason) {
}
