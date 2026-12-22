package com.korur.oba.support;

// 1. Framework-level
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

// 2. Third-party
import org.hibernate.cfg.AvailableSettings;

// 3. Java SDK
import java.util.Map;

// 4. Internal

/**
 * Purpose:
 * Registers {@link RequestStatements} with Hibernate, so an integration test can count the statements of
 * its own request.
 *
 * Bigger picture:
 * {@link ObaIntegrationTest} imports this for every integration test. A single test class that imported
 * it would get an application context of its own, and the application would start once more.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@TestConfiguration
public class RequestStatementsConfiguration {

    /**
     * Purpose:
     * Hands Hibernate the inspector that sees every statement before it runs.
     *
     * Bigger picture:
     * Hibernate accepts one inspector per session factory. Without this one, {@link RequestStatements#ranBy}
     * records nothing and refuses the count.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-22
     * @updated 2026-12-22
     * @return the customizer that Spring Boot applies when it builds the session factory
     */
    @Bean
    HibernatePropertiesCustomizer requestStatementsCustomizer() {
        // Give Hibernate the recorder; it notes nothing until a test counts a request.
        return (Map<String, Object> properties) ->
                properties.put(AvailableSettings.STATEMENT_INSPECTOR, new RequestStatements());
    }
}
