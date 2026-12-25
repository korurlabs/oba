package com.korur.oba.connect.stalwart.dto;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;

// 3. Java SDK
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("A mail that is made on the mail server")
class StalwartNewEmailUnitTest {

    @Nested
    @DisplayName("Whether files go with it")
    class HasFiles {

        @Test
        @DisplayName("One with an attachment has files")
        void attachment_isAFile() {
            // Act and Assert: the mail server reads it into its memory.
            assertThat(StalwartNewEmail.builder().attachments(List.of(Map.of("blobId", "b1"))).build().hasFiles())
                    .isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @NullAndEmptySource
        @DisplayName("One without attachments has none")
        void noAttachments_areNoFiles(List<Map<String, String>> attachments) {
            // Act and Assert: only text.
            assertThat(StalwartNewEmail.builder().attachments(attachments).build().hasFiles()).isFalse();
        }
    }
}
