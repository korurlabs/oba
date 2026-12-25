package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import org.mockito.ArgumentCaptor;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.drive.document.dto.response.DocumentDetailResponse;
import com.korur.oba.apps.drive.document.service.DocumentService;
import com.korur.oba.apps.mail.mapper.MailboxDriveMapper;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.StalwartServerStub.StoredBlob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Saving a file of a mail in Drive")
class MailboxDriveServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID documentId = UUID.randomUUID();
    private final UUID folderId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();
    private final DocumentService documentService = mock(DocumentService.class);

    private MailTestBench bench;
    private MailboxDriveServiceImpl service;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        bench.stalwart.answerMethod("Email/get", """
                {"list":[{"id":"m1","mailboxIds":{"f-inbox":true},
                 "attachments":[{"blobId":"b1","name":"../offer.pdf","type":"text/html","size":5}]}]}""");
        service = new MailboxDriveServiceImpl(bench.queryService, documentService, new MailboxDriveMapper(),
                bench.loggingService);
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("Saving")
    class SaveAttachment {

        private MultipartFile saveOffer() {
            // A Drive that takes the file.
            DocumentDetailResponse document = mock(DocumentDetailResponse.class);
            when(document.id()).thenReturn(documentId);
            when(documentService.upload(eq(organizationId), eq(user), eq(folderId), isNull(), any()))
                    .thenReturn(document);
            assertThat(service.saveAttachment(organizationId, user, "own.m1", "b1", folderId).documentId())
                    .isEqualTo(documentId);
            ArgumentCaptor<MultipartFile> file = ArgumentCaptor.forClass(MultipartFile.class);
            verify(documentService).upload(eq(organizationId), eq(user), eq(folderId), isNull(), file.capture());
            return file.getValue();
        }

        @Test
        @DisplayName("Drive gets the file under its safe name")
        void name_isClean() {
            // Act and Assert: no path in it.
            assertThat(saveOffer().getOriginalFilename()).isEqualTo("offer.pdf");
        }

        @Test
        @DisplayName("The type the sender gave the file is not passed on")
        void senderType_isNotTrusted() {
            // Act and Assert: it said that it was a page.
            assertThat(saveOffer().getContentType()).isEqualTo("application/octet-stream");
        }

        @Test
        @DisplayName("Drive can read the file again after a failed try")
        void file_isReadFromTheBeginning() throws IOException {
            // Arrange: the file on the mail server.
            bench.stalwart.storeBlob(MailTestBench.AYLA_ACCOUNT, "b1", new StoredBlob("text/html",
                    "offer".getBytes(StandardCharsets.UTF_8)));

            // Act: read it twice.
            MultipartFile file = saveOffer();

            // Assert: whole each time.
            assertThat(file.getBytes()).hasSize(5);
            assertThat(file.getBytes()).hasSize(5);
        }

        @Test
        @DisplayName("A file over the limit never reaches Drive")
        void largeFile_isRefused() {
            // Arrange: one byte too many.
            bench.stalwart.answerMethod("Email/get", """
                    {"list":[{"id":"m1","mailboxIds":{"f-inbox":true},
                     "attachments":[{"blobId":"b1","name":"film.mp4","type":"video/mp4","size":26214401}]}]}""");

            // Act and Assert: refused before a byte is fetched.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "own.m1", "b1", folderId))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(documentService);
        }

        @Test
        @DisplayName("A file the mail does not have never reaches Drive")
        void unknownFile_isNotFound() {
            // Act and Assert: the id of a file of another mail.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "own.m1", "b2", folderId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(documentService);
        }

        @Test
        @DisplayName("A file of a mailbox the user is not in never reaches Drive")
        void foreignMail_isNotFound() {
            // Arrange: Berk is not in info.
            bench.signIn(MailTestBench.BERK);

            // Act and Assert: not found, and Drive is not asked.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "info.m1", "b1", null))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(documentService);
        }
    }
}
