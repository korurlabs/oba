package com.korur.oba.connect.stalwart.dto;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Someone who takes part in an event")
class StalwartParticipantUnitTest {

    @Nested
    @DisplayName("The mail address")
    class Address {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"mailto:ayla@example.test", "MAILTO:ayla@example.test", "ayla@example.test"})
        @DisplayName("It has no scheme before it")
        void scheme_isRemoved(String calendarAddress) {
            // Act and Assert: the plain address.
            assertThat(new StalwartParticipant("Ayla", calendarAddress, null, null, null).address())
                    .isEqualTo("ayla@example.test");
        }

        @Test
        @DisplayName("The older field counts when the newer one is missing")
        void olderField_isRead() {
            // Act and Assert: where answers go by mail.
            assertThat(new StalwartParticipant("Ayla", null, null, Map.of("imip", "mailto:ayla@example.test"), null)
                    .address()).isEqualTo("ayla@example.test");
        }

        @Test
        @DisplayName("A participant without an address has an empty one")
        void noAddress_isEmpty() {
            // Act and Assert: never null.
            assertThat(new StalwartParticipant("Room 1", null, null, null, null).address()).isEmpty();
        }
    }
}
