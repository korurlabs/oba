package com.korur.oba.connect.stalwart.properties;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("The settings of the mail server")
class StalwartPropertiesUnitTest {

    private final StalwartProperties properties = new StalwartProperties();

    @Nested
    @DisplayName("Whether Oba can create accounts")
    class CanManageAccounts {

        @Test
        @DisplayName("It can with an address and a key")
        void addressAndKey_areEnough() {
            // Arrange: both.
            properties.setInternalUrl("https://mail.example.test");
            properties.setManagementApiKey("key");

            // Act and Assert: yes.
            assertThat(properties.canManageAccounts()).isTrue();
        }

        @ParameterizedTest(name = "<{0}>")
        @NullSource
        @ValueSource(strings = {"", " "})
        @DisplayName("It cannot without a key")
        void missingKey_isNotEnough(String key) {
            // Arrange: only the address, with which people can read their mail.
            properties.setInternalUrl("https://mail.example.test");
            properties.setManagementApiKey(key);

            // Act and Assert: no.
            assertThat(properties.canManageAccounts()).isFalse();
        }

        @Test
        @DisplayName("It cannot without an address")
        void missingAddress_isNotEnough() {
            // Arrange: only the key.
            properties.setManagementApiKey("key");

            // Act and Assert: there is no server to ask.
            assertThat(properties.canManageAccounts()).isFalse();
        }
    }
}
