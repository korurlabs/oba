package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

// 4. Internal
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * Pins which APL_UPS code each failed answer of Apple becomes.
 */
@DisplayName("Translating Apple's failed answers")
class AppleErrorTranslatorUnitTest {

    @Nested
    @DisplayName("Translating a failed status")
    class FromStatus {

        @ParameterizedTest
        @CsvSource({"400, APL_UPS_002", "403, APL_UPS_002", "429, APL_UPS_002", "301, APL_UPS_001",
                "500, APL_UPS_001", "503, APL_UPS_001"})
        @DisplayName("A 4xx is a refusal, every other failed status means Apple was not reachable")
        void status_becomesItsCode(int status, String code) {
            // Act: translate the status.
            ApplicationException exception = AppleErrorTranslator.fromStatus(status);

            // Assert: a 502 with the code.
            assertThat(exception).isInstanceOf(BadGatewayException.class);
            assertThat(exception.getErrorCode()).isEqualTo(code);
        }
    }

    @Nested
    @DisplayName("Translating a refused cursor")
    class CursorExpired {

        @Test
        @DisplayName("A refused cursor is its own code, so the caller can read the list again")
        void cursorExpired_isItsOwnCode() {
            // Act: translate the refusal.
            ApplicationException exception = AppleErrorTranslator.cursorExpired();

            // Assert: a 502 with APL_UPS_007.
            assertThat(exception).isInstanceOf(BadGatewayException.class);
            assertThat(exception.getErrorCode()).isEqualTo("APL_UPS_007");
        }
    }
}
