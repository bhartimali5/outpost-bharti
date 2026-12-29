package com.thub.outpost.mentor.entity;

import jakarta.persistence.Embeddable;

/** One link on a mentor's profile, for example label "LinkedIn" and the address. Stored in the mentor_link table. */
@Embeddable
public record MentorLink(String label, String url) {
}
