package com.thub.outpost.mentor.dto;

import com.thub.outpost.mentor.entity.MentorLink;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.hibernate.validator.constraints.URL;

/**
 * PUT /api/v1/admin/mentors/{id}: a full replace of the content fields. Status is not here: it changes only through
 * approve and reject. Published is not here either: approve sets it; soft-delete clears it.
 */
public record AdminMentorUpdateRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 2048) @URL(regexp = "^https?://.+") String photoUrl,
        @NotBlank @Size(max = 255) String headline,
        @Size(max = 5000) String bio,
        @Size(max = 5000) String experience,
        @NotBlank @Size(max = 2048)
        @jakarta.validation.constraints.Pattern(regexp = "(?i)^https://([a-z0-9-]+\\.)*cal\\.com/\\S+$",
                message = "must be a https://cal.com/... address")
        String calcomUrl,
        List<@Valid LinkRequest> links) {

    /** One link on the mentor's profile. The label is what the button shows; the URL is where it goes. */
    public record LinkRequest(@NotBlank @Size(max = 100) String label, @NotBlank @Size(max = 2048) @URL String url) {
        public MentorLink toEntity() {
            return new MentorLink(label(), url());
        }
    }

    public AdminMentorUpdateRequest {
        photoUrl = photoUrl == null || photoUrl.isBlank() ? null : photoUrl.trim();
        links = links == null ? List.of() : List.copyOf(links);
    }
}
