package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import org.mockito.ArgumentCaptor;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.drive.document.dto.response.DocumentDetailResponse;
import com.korur.oba.apps.drive.document.service.DocumentService;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.helper.MailTemporaryFileHelper;
import com.korur.oba.apps.mail.mapper.MailboxDriveMapper;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.IntegrationErrorException;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.StalwartServerStub.ReceivedRequest;
import com.korur.oba.support.StalwartServerStub.StoredBlob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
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
    private MailTemporaryFileHelper temporaryFileHelper;
    private MailboxDriveServiceImpl service;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        bench.stalwart.answerMethod("Email/get", """
                {"list":[{"id":"m1","mailboxIds":{"f-inbox":true},
                 "attachments":[{"blobId":"b1","name":"../offer.pdf","type":"text/html","size":5}]}]}""");
        temporaryFileHelper = spy(new MailTemporaryFileHelper(bench.validator, bench.loggingService));
        service = new MailboxDriveServiceImpl(bench.accessHelper, bench.queryService, bench.transferLimiter,
                temporaryFileHelper, documentService, new MailboxDriveMapper(), bench.loggingService);
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("Saving")
    class SaveAttachment {

        private final List<byte[]> contents = new ArrayList<>();

        private MultipartFile saveOffer() {
            // A Drive whose storage takes the file at its second try.
            bench.stalwart.storeBlob(MailTestBench.AYLA_ACCOUNT, "b1", new StoredBlob("text/html",
                    "offer".getBytes(StandardCharsets.UTF_8)));
            DocumentDetailResponse document = mock(DocumentDetailResponse.class);
            when(document.id()).thenReturn(documentId);
            when(documentService.upload(eq(organizationId), eq(user), eq(folderId), isNull(), any()))
                    .thenAnswer(call -> {
                        MultipartFile file = call.getArgument(4);
                        contents.add(file.getBytes());
                        contents.add(file.getInputStream().readAllBytes());
                        return document;
                    });
            assertThat(service.saveAttachment(organizationId, user, "own.m1", "b1", folderId).documentId())
                    .isEqualTo(documentId);
            ArgumentCaptor<MultipartFile> file = ArgumentCaptor.forClass(MultipartFile.class);
            verify(documentService).upload(eq(organizationId), eq(user), eq(folderId), isNull(), file.capture());
            return file.getValue();
        }

        private int countDownloads() {
            int downloads = 0;
            for (ReceivedRequest request : bench.stalwart.requests()) {
                if (request.path().startsWith("/jmap/download/")) {
                    downloads++;
                }
            }
            return downloads;
        }

        private void assertNothingIsLeft() {
            // The copy is gone, and the next file gets its turn.
            ArgumentCaptor<Path> copy = ArgumentCaptor.forClass(Path.class);
            verify(temporaryFileHelper).delete(copy.capture());
            assertThat(copy.getValue()).doesNotExist();
            bench.transferLimiter.enterUpload(MailTestBench.AYLA_ACCOUNT).close();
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
        @DisplayName("Drive can read the file again after a failed try, and the mail server is asked once")
        void file_isFetchedOnce() {
            // Act: Drive reads it twice.
            saveOffer();

            // Assert: whole each time, and nothing stays behind.
            assertThat(contents).hasSize(2).allSatisfy(content -> assertThat(content).hasSize(5));
            assertThat(countDownloads()).isEqualTo(1);
            assertNothingIsLeft();
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"500,STW_UPS_001", "404,STW_NOT_003", "401,GEN_AUT_001"})
        @DisplayName("A mail server that fails at the file itself is asked once, and the user gets its own error")
        void failedDownload_isTheMailServers(int status, String code) {
            // Arrange: the mail is read, but its file does not come.
            bench.stalwart.failDownloadsWith(status);

            // Act and Assert: not a failure of the storage.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "own.m1", "b1", folderId))
                    .isInstanceOfSatisfying(ApplicationException.class, exception ->
                            assertThat(exception.getErrorCode()).isEqualTo(code));
            assertThat(countDownloads()).isEqualTo(1);
            verify(documentService, never()).upload(any(), any(), any(), any(), any());
            assertNothingIsLeft();
        }

        @Test
        @DisplayName("A failure of the storage stays its own, and nothing is left on the disk")
        void failedStorage_leavesNothing() {
            // Arrange: the storage is away.
            bench.stalwart.storeBlob(MailTestBench.AYLA_ACCOUNT, "b1", new StoredBlob("text/html", new byte[]{1}));
            when(documentService.upload(any(), any(), any(), any(), any()))
                    .thenThrow(new IntegrationErrorException(ExceptionDomainAzureError.UPS_AZURE_BLOB_UPLOAD));

            // Act and Assert: the storage's error.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "own.m1", "b1", folderId))
                    .isInstanceOf(IntegrationErrorException.class);
            assertNothingIsLeft();
        }

        @Test
        @DisplayName("Without access to Drive or the folder nothing is fetched")
        void refusedByDrive_fetchesNothing() {
            // Arrange: no Drive for this user.
            doThrow(new ForbiddenException()).when(documentService).verifyUploadAccess(organizationId, user, folderId);

            // Act and Assert: refused before the mail server is asked for the file.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "own.m1", "b1", folderId))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(countDownloads()).isZero();
            verifyNoInteractions(temporaryFileHelper);
        }

        @Test
        @DisplayName("Without a turn nothing is fetched")
        void noTurn_fetchesNothing() {
            // Arrange: too many files are on their way.
            doThrow(new TooManyRequestsException()).when(bench.transferLimiter)
                    .enterUpload(MailTestBench.AYLA_ACCOUNT);

            // Act and Assert: refused, with no copy on the disk.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "own.m1", "b1", folderId))
                    .isInstanceOf(TooManyRequestsException.class);
            assertThat(countDownloads()).isZero();
            verifyNoInteractions(temporaryFileHelper);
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
            verify(documentService, never()).upload(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("A file of a blocked mail never reaches Drive")
        void fileOfABlockedMail_isRefused() {
            // Arrange: the mail is in Blocked.
            bench.stalwart.answerMethod("Email/get", """
                    {"list":[{"id":"m1","mailboxIds":{"f-junk":true},"keywords":{},
                     "attachments":[{"blobId":"b1","name":"a.pdf","type":"application/pdf","size":5}]}]}""");

            // Act and Assert: refused before a byte is fetched.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "own.m1", "b1", folderId))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_FILES_BLOCKED.getMessage());
            assertThat(countDownloads()).isZero();
            verify(documentService, never()).upload(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("A file the mail does not have never reaches Drive")
        void unknownFile_isNotFound() {
            // Act and Assert: the id of a file of another mail.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "own.m1", "b2", folderId))
                    .isInstanceOf(NotFoundException.class);
            verify(documentService, never()).upload(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("A file of a mailbox the user is not in never reaches Drive")
        void foreignMail_isNotFound() {
            // Arrange: Berk is not in info.
            bench.signIn(MailTestBench.BERK);

            // Act and Assert: not found, and Drive is not asked.
            assertThatThrownBy(() -> service.saveAttachment(organizationId, user, "info.m1", "b1", null))
                    .isInstanceOf(NotFoundException.class);
            verify(documentService, never()).upload(any(), any(), any(), any(), any());
        }
    }
}
