package com.korur.oba.connect.eurooffice.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 3. Java SDK
import java.io.IOException;
import java.net.URI;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.eurooffice.constant.EuroOfficeConstant;
import com.korur.oba.connect.eurooffice.dto.EuroOfficeEditedFile;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

class EuroOfficeClientUnitTest {

    private static final String INTERNAL_URL = "http://euro-office-service";
    private static final String PUBLIC_URL = "https://otak.example.test/office";
    private static final String FILE_PATH = "/cache/files/data/blob-key_42/output.docx/output.docx";
    private static final String FILE_QUERY = "md5=abc&expires=1766140000&filename=output.docx";

    private final EuroOfficeProperties properties = new EuroOfficeProperties();
    private MockRestServiceServer editorServer;
    private EuroOfficeClient client;

    @BeforeEach
    void setUp() {
        properties.setPublicUrl(PUBLIC_URL + "/");
        properties.setInternalUrl(INTERNAL_URL);
        properties.setBackendUrl("http://oba-api-service");
        properties.setJwtSecret("a-shared-secret-of-at-least-32-bytes");
        RestClient.Builder builder = RestClient.builder();
        editorServer = MockRestServiceServer.bindTo(builder).build();
        client = new EuroOfficeClient(builder.build(), properties, mock(LoggingService.class));
    }

    @Nested
    @DisplayName("Downloading the edited file a save callback names")
    class DownloadEditedFile {

        @Test
        @DisplayName("The file is fetched from the internal editor address, without the public path")
        void publicCallbackAddress_isFetchedFromTheInternalAddress() throws Exception {
            // Arrange: the editor server serves the file under its internal address, without /office.
            editorServer.expect(requestTo(URI.create(INTERNAL_URL + FILE_PATH + "?" + FILE_QUERY)))
                    .andExpect(method(HttpMethod.GET))
                    .andRespond(withSuccess("edited", MediaType.APPLICATION_OCTET_STREAM));

            // Act: download the file the callback names under the public path.
            EuroOfficeEditedFile editedFile = client.downloadEditedFile(PUBLIC_URL + FILE_PATH + "?" + FILE_QUERY);

            // Assert: the temporary file holds the bytes, and closing it deletes it.
            assertThat(editedFile.size()).isEqualTo(6);
            assertThat(Files.readString(editedFile.file())).isEqualTo("edited");
            editedFile.close();
            assertThat(editedFile.file()).doesNotExist();
            editorServer.verify();
        }

        @Test
        @DisplayName("Without a public path the file path is taken as given")
        void publicAddressWithoutPath_keepsTheFilePath() throws Exception {
            // Arrange: the editor has a host of its own, and serves the file under its internal address.
            properties.setPublicUrl("https://office.example.test");
            editorServer.expect(requestTo(URI.create(INTERNAL_URL + FILE_PATH)))
                    .andRespond(withSuccess("edited", MediaType.APPLICATION_OCTET_STREAM));

            // Act: download the file the callback names on the editor's host.
            EuroOfficeEditedFile editedFile = client.downloadEditedFile("https://office.example.test" + FILE_PATH);

            // Assert: the file was fetched.
            assertThat(editedFile.size()).isEqualTo(6);
            editedFile.close();
            editorServer.verify();
        }

        @ParameterizedTest
        @ValueSource(strings = {"http://evil.test/admin", "http://evil.test/office/cache/files/../admin",
                "http://evil.test/office/cache/files/%2e%2e/admin", "not a url",
                "https://otak.example.test/cache/files/data/key/output.docx",
                "https://otak.example.test/officeX/cache/files/data/key/output.docx",
                "https://otak.example.test/office"})
        @DisplayName("An address outside the editor's file cache is refused and never called")
        void addressOutsideTheFileCache_isRefusedWithoutACall(String editedFileUrl) {
            // Act and Assert: the address is refused, and the editor server got no request.
            assertThatThrownBy(() -> client.downloadEditedFile(editedFileUrl))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "EUO_API_001");
            editorServer.verify();
        }

        @Test
        @DisplayName("A failing editor server is reported as unavailable")
        void editorServerError_isUnavailable() throws IOException {
            // Arrange: the editor server answers 500.
            editorServer.expect(requestTo(URI.create(INTERNAL_URL + FILE_PATH)))
                    .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
            Set<Path> temporaryFilesBefore = listTemporaryFiles();

            // Act and Assert: the download fails as unavailable and leaves no temporary file.
            assertThatThrownBy(() -> client.downloadEditedFile(PUBLIC_URL + FILE_PATH))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "EUO_UPS_001");
            assertThat(listTemporaryFiles()).isSubsetOf(temporaryFilesBefore);
        }

        @Test
        @DisplayName("A file larger than a document may be is refused")
        void fileOverTheLimit_isRefused() throws IOException {
            // Arrange: a limit of five bytes and a six-byte file.
            properties.setMaxFileBytes(5);
            editorServer.expect(requestTo(URI.create(INTERNAL_URL + FILE_PATH)))
                    .andRespond(withSuccess("edited", MediaType.APPLICATION_OCTET_STREAM));
            Set<Path> temporaryFilesBefore = listTemporaryFiles();

            // Act and Assert: the download fails as too large and leaves no temporary file.
            assertThatThrownBy(() -> client.downloadEditedFile(PUBLIC_URL + FILE_PATH))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "EUO_UPS_002");
            assertThat(listTemporaryFiles()).isSubsetOf(temporaryFilesBefore);
        }

        @Test
        @DisplayName("Without the integration nothing is fetched")
        void notConfigured_isRefusedWithoutACall() {
            // Arrange: the internal address is blank.
            properties.setInternalUrl(" ");

            // Act and Assert: the download fails as not configured, and no request was sent.
            assertThatThrownBy(() -> client.downloadEditedFile(PUBLIC_URL + FILE_PATH))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "EUO_INT_001");
            editorServer.verify();
        }
    }

    private static Set<Path> listTemporaryFiles() throws IOException {
        Set<Path> temporaryFiles = new HashSet<>();
        Path temporaryDirectory = Path.of(System.getProperty("java.io.tmpdir"));
        String pattern = EuroOfficeConstant.TEMP_FILE_PREFIX + "*" + EuroOfficeConstant.TEMP_FILE_SUFFIX;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(temporaryDirectory, pattern)) {
            for (Path file : files) {
                temporaryFiles.add(file);
            }
        }
        return temporaryFiles;
    }
}
