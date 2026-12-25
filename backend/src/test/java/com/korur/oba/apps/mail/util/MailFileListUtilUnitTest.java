package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link MailFileListUtil}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("The files of a mail")
class MailFileListUtilUnitTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, Object> PHOTO = Map.of("blobId", "photo", "size", 1, "type", "image/jpeg");
    private static final Map<String, Object> OFFER = Map.of("blobId", "offer", "size", 1, "type", "application/pdf");

    private static Map<String, Object> text(String blobId, String type) {
        return Map.of("blobId", blobId, "size", 1, "type", type);
    }

    private StalwartEmail email(List<Map<String, Object>> attachments, List<Map<String, Object>> textBody,
                                List<Map<String, Object>> htmlBody) {
        return JSON.convertValue(Map.of("id", "m1", "attachments", attachments, "textBody", textBody,
                "htmlBody", htmlBody), StalwartEmail.class);
    }

    @Nested
    @DisplayName("Listing them")
    class ListFiles {

        @Test
        @DisplayName("A photo in both bodies comes once, after the attachments, and the text is no file")
        void photoInBothBodies_isListedOnce() {
            // Arrange: text and a photo in the plain and in the HTML body, and an attachment.
            StalwartEmail email = email(List.of(OFFER), List.of(text("t1", "text/plain"), PHOTO),
                    List.of(text("t2", "TEXT/HTML"), PHOTO));

            // Act and Assert: the attachment first.
            assertThat(MailFileListUtil.list(email)).extracting(StalwartEmailPart::blobId)
                    .containsExactly("offer", "photo");
        }

        @Test
        @DisplayName("A file that is attached and also shown in the text comes once")
        void attachedPhotoInTheText_isListedOnce() {
            // Arrange: the same photo at both places.
            StalwartEmail email = email(List.of(PHOTO), List.of(PHOTO), List.of());

            // Act and Assert: one file.
            assertThat(MailFileListUtil.list(email)).extracting(StalwartEmailPart::blobId).containsExactly("photo");
        }

        @Test
        @DisplayName("A mail of text only has no files")
        void textOnly_hasNoFiles() {
            // Arrange: one text part.
            StalwartEmail email = email(List.of(), List.of(text("t1", "text/plain")), List.of());

            // Act and Assert: nothing to list.
            assertThat(MailFileListUtil.list(email)).isEmpty();
        }
    }
}
