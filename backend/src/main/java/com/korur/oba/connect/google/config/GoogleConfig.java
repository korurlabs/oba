package com.korur.oba.connect.google.config;

// 1. Framework-level
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.google.validator.GoogleConnectionValidator;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;

/**
 * Purpose:
 * Has the settings of the deployment's one Google connection checked when the server starts.
 *
 * Bigger picture:
 * The connection is optional, so a mistake in it shows in the log at startup and never keeps the server from
 * running.
 * The check concerns the configuration of the connection, so it sits in its configuration class, as the check of
 * the Korur login sits in {@link com.korur.oba.connect.keycloak.config.KeycloakConfig}. That one runs while a client is
 * created; this one listens for the start of the server, so it does not depend on a client.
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
        // No request leads here, so the check gets an id of its own by which its log lines can be read together.
        LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
        try {
            // An exception here would stop the application. None is caught, because the check does no I/O and never
            // throws.
            googleConnectionValidator.logIncompleteConfiguration();
        } finally {
            // The thread goes on with other work, which must not log under this id.
            LoggingMdc.clearManagedContext();
        }
    }
}
