package com.korur.oba.connect.eurooffice.config;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;

// 4. Internal
import com.korur.oba.connect.eurooffice.constant.EuroOfficeConstant;
import com.korur.oba.connect.eurooffice.helper.EuroOfficeJwtHelper;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.eurooffice.constant.config.EuroOfficeConfigLogConstant.*;

/**
 * Configuration of the Euro Office integration.
 *
 * The beans exist whether or not the keys are set, so callers can always ask
 * {@link EuroOfficeProperties#isConfigured}; while it answers false no token is signed or trusted.
 */
@Configuration
@RequiredArgsConstructor
public class EuroOfficeConfig {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(EuroOfficeConfig.class);

    private final LoggingService loggingService;

    /**
     * Creates the Euro Office properties bean.
     *
     * @return the bound properties
     */
    @Bean
    @ConfigurationProperties(prefix = EuroOfficeConstant.PROPERTIES_PREFIX)
    public EuroOfficeProperties euroOfficeProperties() {
        return new EuroOfficeProperties();
    }

    /**
     * Creates the helper that signs and verifies the editor's tokens and logs whether the integration is on.
     *
     * @param properties the editor server's configuration
     * @param clock      the application clock
     * @return the helper
     */
    @Bean
    public EuroOfficeJwtHelper euroOfficeJwtHelper(EuroOfficeProperties properties, Clock clock) {
        // Say at startup whether documents open in the editor, so a missing key shows before the first refusal.
        if (properties.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, INTEGRATION_ENABLED);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, INTEGRATION_DISABLED, EuroOfficeConstant.MIN_SECRET_BYTES);
        }
        return new EuroOfficeJwtHelper(properties, clock, loggingService);
    }
}
