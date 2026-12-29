package com.thub.outpost.offer.entity;

/** What kind of benefit an offer is. Stored as its name (VARCHAR) via @Enumerated(STRING), never as a number. */
public enum OfferCategory {
    CLOUD,
    DEV_TOOLS,
    BUSINESS_TOOLS,
    SERVICES
}
