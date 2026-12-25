package com.korur.oba.apps.mail.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.drive.document.dto.response.DocumentDetailResponse;
import com.korur.oba.apps.mail.dto.response.MailboxDriveResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Mapping a file that was saved in Drive")
class MailboxDriveMapperUnitTest {

    @Nested
    @DisplayName("Mapping the document")
    class ToResponse {

        @Test
        @DisplayName("Its id opens it in Drive")
        void document_givesItsId() {
            // Arrange: what Drive answers.
            UUID documentId = UUID.randomUUID();
            DocumentDetailResponse document = mock(DocumentDetailResponse.class);
            when(document.id()).thenReturn(documentId);

            // Act and Assert: the id.
            assertThat(new MailboxDriveMapper().toResponse(document)).isEqualTo(new MailboxDriveResponse(documentId));
        }
    }
}
