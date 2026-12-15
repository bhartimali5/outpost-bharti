package com.thub.outpost.common.email;

/** One plain-text email. */
public record EmailMessage(String to, String subject, String body) {
}
