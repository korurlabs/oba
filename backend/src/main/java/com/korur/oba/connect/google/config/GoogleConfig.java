package com.korur.oba.connect.google.config;

// 1. Framework-level
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.google.validator.GoogleConnectionValidator;

/**
 * Purpose:
 * Has the settings of the deployment's one Google connection checked when the server starts.
 *
 * Bigger picture:
 * The connection is optional, so a mistake in it shows in the log at startup and never keeps the server from
 * running.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@Configuration
@RequiredArgsConstructor
public class GoogleConfig {

    private final GoogleConnectionValidator googleConnectionValidator;

    /**
     * Purpose:
     * Tells the operator at startup which settings are missing, before the first use of the connection fails.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     */
    @EventListener(ApplicationReadyEvent.class)
    public void logIncompleteConfigurationOnApplicationReady() {
        // An exception here would stop the application. None is caught, because the check does no I/O and never throws.
        googleConnectionValidator.logIncompleteConfiguration();
    }
}
