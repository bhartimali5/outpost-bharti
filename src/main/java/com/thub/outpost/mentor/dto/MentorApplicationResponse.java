package com.thub.outpost.mentor.dto;

/** What the applicant gets back: the application is waiting for T-Hub. Nothing else is returned (no ids, no email). */
public record MentorApplicationResponse(String status) {

    public static MentorApplicationResponse pending() {
        return new MentorApplicationResponse("PENDING");
    }
}
