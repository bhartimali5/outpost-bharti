package com.thub.outpost.mentor.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.hibernate.validator.constraints.URL;

/**
 * Body of POST /api/v1/mentors/apply (OP-040): the public mentor application form.
 *
 * <ul>
 *   <li>{@code calcomUrl} must be a https address on cal.com or one of its subdomains, with a path (the mentor's
 *       booking page). The pattern needs the host to END at "cal.com/", so "https://cal.com.evil.example/x" and
 *       "https://cal.com@evil.example/x" are refused.</li>
 *   <li>{@code expertise}: 1 to 5 topics. Names that are not yet tags are created (see MentorApplicationService).</li>
 *   <li>{@code photoUrl} and {@code linkedinUrl} are optional; a blank value counts as "not given". A LinkedIn address
 *       must be https on linkedin.com.</li>
 * </ul>
 */
public record MentorApplicationRequest(
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 255) String headline,
        @NotBlank @Size(max = 5000) String bio,
        @NotNull @Size(min = 1, max = 5, message = "must have 1 to 5 topics")
        List<@NotBlank @Size(max = 100) String> expertise,
        @NotBlank @Size(max = 2048)
        @Pattern(regexp = "(?i)^https://([a-z0-9-]+\\.)*cal\\.com/\\S+$", message = "must be a https://cal.com/... address")
        String calcomUrl,
        @Size(max = 2048) @URL(regexp = "^https?://.+") String photoUrl,
        @Size(max = 2048)
        @Pattern(regexp = "(?i)^https://([a-z0-9-]+\\.)*linkedin\\.com/\\S+$",
                message = "must be a https://...linkedin.com/... address")
        String linkedinUrl) {

    /** A blank optional field (what an empty form input sends) counts as "not given". */
    public MentorApplicationRequest {
        photoUrl = blankToNull(photoUrl);
        linkedinUrl = blankToNull(linkedinUrl);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
