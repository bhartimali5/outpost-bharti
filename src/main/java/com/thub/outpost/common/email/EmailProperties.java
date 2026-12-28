package com.thub.outpost.common.email;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** outpost.email.*: settings shared by every email the application sends. */
@ConfigurationProperties("outpost.email")
public record EmailProperties(String from) {
}
