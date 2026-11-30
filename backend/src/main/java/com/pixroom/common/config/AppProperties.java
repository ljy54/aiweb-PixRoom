package com.pixroom.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String origin,
        String jwtSecret,
        String dataSecret,
        int jwtDays,
        String storageRoot,
        long maxUploadBytes
) {
    public AppProperties {
        if (origin == null || origin.isBlank()) {
            origin = "http://127.0.0.1:5173";
        }
        if (jwtDays <= 0) {
            jwtDays = 7;
        }
        if (storageRoot == null || storageRoot.isBlank()) {
            storageRoot = "./data/uploads";
        }
        if (maxUploadBytes <= 0) {
            maxUploadBytes = 5 * 1024 * 1024;
        }
    }
}