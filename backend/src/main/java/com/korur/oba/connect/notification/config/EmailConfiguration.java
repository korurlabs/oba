package com.korur.oba.connect.notification.config;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmailConfiguration {

    @Value("${sensey.notification.default-sender}")
    private String defaultSender;

    @Value("${sensey.logo.url}")
    private String senseyLogoUrl;

    public String getDefaultSender() {
        return defaultSender;
    }

    public String getSenseyLogoUrl() {
        return senseyLogoUrl;
    }
}
