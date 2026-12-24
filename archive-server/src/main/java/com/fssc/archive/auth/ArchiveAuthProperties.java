package com.fssc.archive.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Getter;
import lombok.Setter;

@Component
@ConfigurationProperties(prefix = "archive.auth")
@Getter
@Setter
public class ArchiveAuthProperties {

    private boolean localLoginEnabled = true;
}
