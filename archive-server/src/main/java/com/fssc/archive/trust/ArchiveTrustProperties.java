package com.fssc.archive.trust;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Getter;
import lombok.Setter;

@Component
@ConfigurationProperties(prefix = "archive.trust")
@Getter
@Setter
public class ArchiveTrustProperties {

    private boolean enabled = true;
    private String tsaUrl = "";
    private String tsaUsername = "";
    private String tsaPassword = "";
    private String trustedCaCert = "";
    private int connectTimeoutSeconds = 3;
    private int readTimeoutSeconds = 5;
}
