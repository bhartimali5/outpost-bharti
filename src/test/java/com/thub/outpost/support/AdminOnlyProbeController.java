package com.thub.outpost.support;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoint OUTSIDE /api/v1/admin/, protected only by @PreAuthorize. It proves wall 2 (method security)
 * works on its own, without the URL rule of wall 1. Found by component scanning, like TestAuth.
 */
@RestController
public class AdminOnlyProbeController {

    @GetMapping("/api/v1/test-probe/admin-only")
    @PreAuthorize("hasRole('ADMIN')")
    public String adminOnly() {
        return "ok";
    }
}
