package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Files on Stalwart")
class StalwartFileClientUnitTest {

    private static final String AYLA = "token-of-ayla";
    private static final String BERK = "token-of-berk";

    private final StalwartProperties properties = new StalwartProperties();
    private StalwartServerStub stalwart;
    private StalwartFileClient client;

    @BeforeEach
    void setUp() throws IOException {
        stalwart = new StalwartServerStub();
        stalwart.allow(AYLA, Map.entry("acc-ayla", "ayla@example.test"), Map.of());
        stalwart.allow(BERK, Map.entry("acc-berk", "berk@example.test"), Map.of());
        stalwart.storeBlob("acc-ayla", "blob-1", new StalwartServerStub.StoredBlob("application/pdf",
                "content".getBytes(StandardCharsets.UTF_8)));
        properties.setInternalUrl(stalwart.url());
        client = new StalwartConfig(new LoggingService()).stalwartFileClient(RestClient.builder(), properties);
    }

    @AfterEach
    void tearDown() {
        stalwart.close();
    }

    @Nested
    @DisplayName("Opening a file")
    class OpenFile {

        @Test
        @DisplayName("The content comes with the user's own token")
        void ownFile_isOpened() throws IOException {
            // Act: open a file of Ayla's mailbox.
            try (InputStream content = client.openFile(AYLA, "acc-ayla", "blob-1")) {

                // Assert: its bytes, asked for with her token.
                assertThat(content.readAllBytes()).asString(StandardCharsets.UTF_8).isEqualTo("content");
            }
            assertThat(stalwart.requests()).singleElement()
                    .satisfies(request -> assertThat(request.authorization()).isEqualTo("Bearer " + AYLA));
        }

        @Test
        @DisplayName("A file of somebody else's mailbox is not given")
        void foreignFile_throwsNotFound() {
            // Act and Assert: the server does not say to Berk whether it exists.
            assertThatThrownBy(() -> client.openFile(BERK, "acc-ayla", "blob-1"))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessage(ExceptionDomainStalwartError.NOT_FILE_FOUND.getMessage());
        }

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({"401,UnauthorizedException", "403,ForbiddenException", "404,NotFoundException",
                "302,BadGatewayException", "500,BadGatewayException"})
        @DisplayName("Each refusal of the server tells the user what they can do")
        void refusedFile_throwsForItsStatus(int status, String exceptionName) {
            // Arrange: the server answers with this status.
            stalwart.failWith(status);

            // Act and Assert: sign in again, ask for access, look for another file, or try later.
            assertThatThrownBy(() -> client.openFile(AYLA, "acc-ayla", "blob-1"))
                    .satisfies(thrown -> assertThat(thrown.getClass().getSimpleName()).isEqualTo(exceptionName));
        }

        @Test
        @DisplayName("An id with a slash stays inside its place of the address")
        void idWithSlash_isEncoded() {
            // Act: the id tries to name another path.
            assertThatThrownBy(() -> client.openFile(AYLA, "acc-ayla", "../../session"))
                    .isInstanceOf(NotFoundException.class);

            // Assert: it was asked for as a file.
            assertThat(stalwart.requests()).singleElement()
                    .satisfies(request -> assertThat(request.path()).startsWith("/jmap/download/acc-ayla/"));
        }

        @Test
        @DisplayName("A server that is down is a bad gateway")
        void serverDown_throwsBadGateway() {
            // Arrange: nothing listens any more.
            stalwart.close();

            // Act and Assert: the caller may try again later.
            assertThatThrownBy(() -> client.openFile(AYLA, "acc-ayla", "blob-1"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Uploading a file")
    class UploadFile {

        @Test
        @DisplayName("The file goes to the user's own mailbox with their own token")
        void file_isUploaded() {
            // Act: upload three bytes.
            String blobId = upload();

            // Assert: the id, and what went over the wire.
            assertThat(blobId).isEqualTo("blob-new");
            StalwartServerStub.ReceivedRequest request = stalwart.requests().getLast();
            assertThat(request.path()).isEqualTo("/jmap/upload/acc-ayla/");
            assertThat(request.authorization()).isEqualTo("Bearer " + AYLA);
            assertThat(request.body()).containsExactly(1, 2, 3);
        }

        @Test
        @DisplayName("A user who uploaded too much is told to wait")
        void tooManyUploads_areToldApart() {
            // Arrange: the server's own limit.
            stalwart.failWith(429);

            // Act and Assert: not a failure of the server.
            assertThatThrownBy(this::upload).isInstanceOf(TooManyRequestsException.class);
        }

        @Test
        @DisplayName("A second file of the same person at the same time can be tried again soon")
        void secondFileAtOnce_saysWhenToTryAgain() {
            // Arrange: the server's word for one request too many.
            stalwart.failWith(400, "{\"type\":\"urn:ietf:params:jmap:error:limit\",\"status\":400,"
                    + "\"limit\":\"maxConcurrentUpload\"}");

            // Act and Assert: with a time to come back.
            assertThatThrownBy(this::upload).isInstanceOfSatisfying(TooManyRequestsException.class,
                    refusal -> assertThat(refusal.getRetryAfter()).isPositive());
        }

        @Test
        @DisplayName("A file over the server's own size limit is not worth a second try")
        void tooLargeForTheServer_fails() {
            // Arrange: another limit under the same word.
            stalwart.failWith(400, "{\"type\":\"urn:ietf:params:jmap:error:limit\",\"status\":400,"
                    + "\"limit\":\"maxSizeUpload\"}");

            // Act and Assert: nobody is told to wait.
            assertThatThrownBy(this::upload).isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("Any other request the server finds wrong is a failure")
        void otherBadRequest_fails() {
            // Arrange: the same status with another reason.
            stalwart.failWith(400);

            // Act and Assert: trying again would not help.
            assertThatThrownBy(this::upload).isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("A token the server does not accept lets the user sign in again")
        void refusedToken_throwsUnauthorized() {
            // Arrange: it answers 401.
            stalwart.failWith(401);

            // Act and Assert: not a server that is away.
            assertThatThrownBy(this::upload).isInstanceOf(UnauthorizedException.class);
        }

        @Test
        @DisplayName("A mailbox the user may not write to is refused")
        void foreignMailbox_throwsForbidden() {
            // Arrange: it answers 403.
            stalwart.failWith(403);

            // Act and Assert: not a server that is away.
            assertThatThrownBy(this::upload).isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("A server that is down is a failure")
        void serverDown_fails() {
            // Arrange: it answers 503.
            stalwart.failWith(503);

            // Act and Assert: the mail server's failure.
            assertThatThrownBy(this::upload).isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("An answer without the file's id is a failure, because no mail could name the file")
        void answerWithoutId_fails() {
            // Arrange: the server says nothing about the file.
            stalwart.answerUpload("{}");

            // Act and Assert: the mail server's failure.
            assertThatThrownBy(this::upload).isInstanceOf(BadGatewayException.class);
        }

        private String upload() {
            return client.uploadFile(AYLA, "acc-ayla", MediaType.APPLICATION_PDF,
                    new ByteArrayResource(new byte[]{1, 2, 3}));
        }
    }
}
