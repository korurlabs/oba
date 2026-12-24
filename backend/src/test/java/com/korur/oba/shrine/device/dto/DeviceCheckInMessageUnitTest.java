package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Unit tests of {@link DeviceCheckInMessage}: a formatted message never shows the Mac's secrets.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@DisplayName("A Mac's check-in message")
class DeviceCheckInMessageUnitTest {

    /**
     * Purpose:
     * The text a log line or an exception message prints for the record.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("toString")
    class ToString {

        /**
         * Purpose:
         * A TokenUpdate formats to its type and flags, without the push token, push magic or serial number.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-21
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("A message prints its type and flags, never a push value, serial number or status report")
        void tokenUpdate_printsNoSecrets() {
            // Arrange: a TokenUpdate that carries every value a Mac can send
            DeviceCheckInMessage message = new DeviceCheckInMessage(DeviceCheckInMessageType.TOKEN_UPDATE,
                    "topic-of-the-mac", "serial-of-the-mac", "udid-of-the-mac", "Mac15,3", "15.2", "24C101",
                    "name-of-the-mac", "token-of-the-mac", "magic-of-the-mac", true, false, null,
                    "report-of-the-mac");

            // Act: format the message as a log line would
            String text = message.toString();

            // Assert: only the type and flags are printed
            assertThat(text).isEqualTo(
                    "DeviceCheckInMessage[messageType=TOKEN_UPDATE, awaitingConfiguration=true, userChannel=false]");
            assertThat(text).doesNotContain("token-of-the-mac", "magic-of-the-mac", "serial-of-the-mac",
                    "report-of-the-mac");
        }
    }
}
