package com.korur.oba.connect.apple.config;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConstant;
import com.korur.oba.connect.apple.properties.AppleProperties;

/**
 * Configuration of the Apple integration of Ulak.
 *
 * The properties exist whether or not any key is set, so the credential provider always starts and reports
 * each capability as on or off.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Configuration
public class AppleConfig {

    /**
     * Creates the Apple properties bean.
     *
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = AppleConstant.PROPERTIES_PREFIX)
    public AppleProperties appleProperties() {
        return new AppleProperties();
    }
}
