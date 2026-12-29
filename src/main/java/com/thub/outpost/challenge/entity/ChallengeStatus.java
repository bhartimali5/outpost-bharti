package com.thub.outpost.challenge.entity;

/** Whether a challenge still accepts responses. Stored as its name (VARCHAR) via @Enumerated(STRING). */
public enum ChallengeStatus {
    OPEN,
    CLOSED
}
