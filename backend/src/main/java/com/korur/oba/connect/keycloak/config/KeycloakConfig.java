package com.korur.oba.connect.keycloak.config;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 4. Internal
import com.korur.oba.connect.keycloak.constant.KeycloakConstant;
import com.korur.oba.connect.keycloak.properties.KeycloakRegistrarProperties;

/**
 * Purpose:
 * Binds the settings of the service account that asks the login server for the registration tokens of Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Configuration
public class KeycloakConfig {

    /**
     * Purpose:
     * Creates the properties bean of the service account.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = KeycloakConstant.PROPERTIES_PREFIX)
    public KeycloakRegistrarProperties keycloakRegistrarProperties() {
        return new KeycloakRegistrarProperties();
    }
}
