package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.springframework.web.client.RestClient;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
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
}
