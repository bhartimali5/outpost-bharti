package com.thub.outpost.founder.entity;

/**
 * What a signed-in user may do. Stored as its name (VARCHAR) via @Enumerated(STRING); never use ordinals.
 * V1 has one shared T-Hub admin account (spec p.6); everyone else is a FOUNDER.
 */
public enum Role {
    FOUNDER,
    ADMIN
}
