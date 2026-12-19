package com.korur.oba.connect.eurooffice.dto;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.List;
import java.util.Map;

/**
 * Proves how a save callback is read from the verified token's payload.
 */
class EuroOfficeCallbackUnitTest {

    @Nested
    @DisplayName("Read a callback from the payload")
    class FromPayload {

        @Test
        @DisplayName("The fields are read as the editor sends them, the status as a number")
        void editorPayload_isRead() {
            // Arrange
            Map<String, Object> payload = Map.of("key", "k1", "status", 2L, "url", "https://e.test/cache/files/x",
                    "users", List.of("u1", "u2"), "filetype", "docx", "actions", List.of());

            // Act
            EuroOfficeCallback callback = EuroOfficeCallback.fromPayload(payload);

            // Assert
            assertThat(callback).isEqualTo(new EuroOfficeCallback("k1", 2, "https://e.test/cache/files/x",
                    List.of("u1", "u2"), "docx"));
        }

        @Test
        @DisplayName("A field of the wrong type is read as missing")
        void wrongTypes_areReadAsMissing() {
            // Arrange
            Map<String, Object> payload = Map.of("key", 5L, "status", "2", "users", List.of(3L, "u1"));

            // Act
            EuroOfficeCallback callback = EuroOfficeCallback.fromPayload(payload);

            // Assert
            assertThat(callback.key()).isNull();
            assertThat(callback.status()).isZero();
            assertThat(callback.url()).isNull();
            assertThat(callback.users()).containsExactly("u1");
        }
    }
}
