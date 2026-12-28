package com.thub.outpost.common.security;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * outpost.security.cors.*: which browser origins (the frontend's address) may call the API.
 * A comma-separated value in the YAML or env var becomes this list.
 */
@ConfigurationProperties("outpost.security.cors")
public record CorsProperties(List<String> allowedOrigins) {
}
