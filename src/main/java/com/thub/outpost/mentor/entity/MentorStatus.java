package com.thub.outpost.mentor.entity;

/**
 * Where a mentor is in the approval flow. Stored as its name (VARCHAR) via @Enumerated(STRING).
 *
 * SEEDED is part of the story's list of values. Mentors loaded from T-Hub's list (OP-037) are stored as APPROVED and
 * published, so nothing creates SEEDED today. PENDING and REJECTED belong to the V2 application flow (OP-040, OP-041).
 */
public enum MentorStatus {
    SEEDED,
    PENDING,
    APPROVED,
    REJECTED
}
