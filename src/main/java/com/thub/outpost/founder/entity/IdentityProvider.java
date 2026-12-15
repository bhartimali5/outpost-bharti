package com.thub.outpost.founder.entity;

/** The ways a founder can sign in (spec p.2). Stored as its name (VARCHAR) via @Enumerated(STRING). */
public enum IdentityProvider {
    GOOGLE,
    LINKEDIN,
    EMAIL
}
