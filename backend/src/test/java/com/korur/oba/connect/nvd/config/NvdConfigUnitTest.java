package com.korur.oba.connect.nvd.config;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Duration;

// 4. Internal
import com.korur.oba.connect.nvd.properties.NvdProperties;

/**
 * Pins the request spacing to NVD's rate limit: 5 requests in 30 seconds without an API key, 50 with one.
 */
@DisplayName("Configuring the NVD client")
class NvdConfigUnitTest {

    @Nested
    @DisplayName("Selecting the request interval")
    class SelectRequestInterval {

        @Test
        @DisplayName("Without an API key, requests are spaced to stay under 5 in 30 seconds")
        void withoutKey_staysUnderFivePerThirtySeconds() {
            // Arrange: no key, or a blank one.
            NvdProperties properties = new NvdProperties();
            properties.setApiKey(" ");

            // Act: select the interval.
            Duration interval = new NvdConfig().selectRequestInterval(properties);

            // Assert: at least 6 seconds apart.
            assertThat(interval).isGreaterThanOrEqualTo(Duration.ofSeconds(6));
        }

        @Test
        @DisplayName("With an API key, requests are spaced to stay under 50 in 30 seconds")
        void withKey_staysUnderFiftyPerThirtySeconds() {
            // Arrange: a key is configured.
            NvdProperties properties = new NvdProperties();
            properties.setApiKey("plain-text-that-must-never-be-printed");

            // Act: select the interval.
            Duration interval = new NvdConfig().selectRequestInterval(properties);

            // Assert: at least 0.6 seconds apart and shorter than without a key.
            assertThat(interval).isGreaterThanOrEqualTo(Duration.ofMillis(600)).isLessThan(Duration.ofSeconds(6));
        }
    }
}
