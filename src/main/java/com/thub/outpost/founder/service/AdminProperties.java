package com.thub.outpost.founder.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * outpost.admin.* (env vars ADMIN_EMAIL and ADMIN_PASSWORD)
 *
 * The credentials of T-Hub's single admin account (OP-027). When either value is blank, no admin is created
 * (this is how tests run). The password is a secret: it comes from the environment and is never logged.
 *
 * @param email    the admin's login email
 * @param password the admin's initial password (10 to 72 bytes, the same rules as sign-up)
 */
@ConfigurationProperties("outpost.admin")
public record AdminProperties(String email, String password) {

    boolean isConfigured() {
        return email != null && !email.isBlank() && password != null && !password.isBlank();
    }
}
