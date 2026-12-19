package com.korur.oba.shrine.document.helper.document;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.eurooffice.helper.EuroOfficeJwtHelper;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.dto.response.document.DocumentEditorResponse;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEditorMode;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserPreferredLanguage;

/**
 * Purpose:
 * Proves the editor config of a document: its key, type, addresses, mode, caller and signature.
 *
 * Bigger picture:
 * The editor server trusts only the signed config and calls back on the addresses in it, so a wrong
 * key splits co-editors and a wrong address saves into the wrong document.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
class DocumentEditorConfigHelperUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");
    private static final String BLOB_KEY = "3f2b8c1e-0d4a-4c55-9a51-6f1d2e3c4b5a";

    private final UUID organizationId = UUID.randomUUID();
    private final EuroOfficeProperties properties = new EuroOfficeProperties();
    private EuroOfficeJwtHelper jwtHelper;
    private DocumentEditorConfigHelper helper;
    private User user;

    /**
     * Purpose:
     * Builds the helper on a configured editor with addresses that end in a slash, and a caller.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @BeforeEach
    void setUp() {
        properties.setPublicUrl("https://otak.example.test/office/");
        properties.setInternalUrl("http://euro-office.test");
        properties.setBackendUrl("http://oba-api.test/");
        properties.setJwtSecret("a-shared-secret-of-at-least-32-bytes");
        jwtHelper = new EuroOfficeJwtHelper(properties, Clock.fixed(NOW, ZoneOffset.UTC), mock(LoggingService.class));
        helper = new DocumentEditorConfigHelper(properties, jwtHelper, mock(LoggingService.class));
        user = User.builder().email("ayse@example.test")
                .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz")
                        .userPreferredLanguage(UserPreferredLanguage.TURKISH).build())
                .build();
        user.setId(UUID.randomUUID());
    }

    private Document wordDocument() {
        return Document.builder().id(UUID.randomUUID()).organizationId(organizationId).kind(DocumentKind.FILE)
                .fileName("Offer 2026.docx").fileSize(2048L)
                .fileBlobUrl("https://blob.example.test/documents/" + BLOB_KEY + ".docx").build();
    }

    @Nested
    @DisplayName("Tell the document key")
    class FindDocumentKey {

        @Test
        @DisplayName("The key is the stored blob's name without its extension")
        void storedFile_returnsTheBlobNameWithoutExtension() {
            // Act
            String documentKey = helper.findDocumentKey(wordDocument());

            // Assert
            assertThat(documentKey).isEqualTo(BLOB_KEY);
        }

        @Test
        @DisplayName("A document without a stored file has no key")
        void noStoredFile_returnsEmpty() {
            // Act
            String documentKey = helper.findDocumentKey(Document.builder().id(UUID.randomUUID()).build());

            // Assert
            assertThat(documentKey).isEmpty();
        }
    }

    @Nested
    @DisplayName("Tell the file type")
    class FindFileType {

        @Test
        @DisplayName("The file type is the lower-case extension of the file name")
        void upperCaseExtension_returnsItInLowerCase() {
            // Arrange
            Document document = Document.builder().fileName("Budget.Final.XLSX").build();

            // Act
            String fileType = helper.findFileType(document);

            // Assert
            assertThat(fileType).isEqualTo("xlsx");
        }

        @Test
        @DisplayName("A file name without extension, or no file name, has no file type")
        void noExtension_returnsEmpty() {
            // Act
            String withoutExtension = helper.findFileType(Document.builder().fileName("README").build());
            String withoutName = helper.findFileType(Document.builder().build());

            // Assert
            assertThat(withoutExtension).isEmpty();
            assertThat(withoutName).isEmpty();
        }
    }

    @Nested
    @DisplayName("Build the signed editor config")
    class BuildEditorResponse {

        @Test
        @DisplayName("The document part names the blob key, the file and the in-cluster download of this tenant")
        @SuppressWarnings("unchecked")
        void editWord_buildsTheDocumentPart() {
            // Arrange
            Document document = wordDocument();

            // Act
            DocumentEditorResponse response = helper.buildEditorResponse(organizationId, document, "docx", user,
                    DocumentEditorMode.EDIT);

            // Assert
            assertThat(response.documentServerUrl()).isEqualTo("https://otak.example.test/office");
            Map<String, Object> documentPart = (Map<String, Object>) response.config().get("document");
            assertThat(documentPart).containsEntry("fileType", "docx").containsEntry("key", BLOB_KEY)
                    .containsEntry("title", "Offer 2026.docx")
                    .containsEntry("url", "http://oba-api.test/documents/integrations/euro-office/"
                            + organizationId + "/" + document.getId() + "/file");
            assertThat((Map<String, Object>) documentPart.get("permissions")).containsEntry("edit", true)
                    .containsEntry("download", true).containsEntry("print", true);
            assertThat(response.config()).containsEntry("documentType", "word");
        }

        @Test
        @DisplayName("The editor part sets the mode, the caller's language and name, the callback and save on close")
        @SuppressWarnings("unchecked")
        void editWord_buildsTheEditorPart() {
            // Arrange
            Document document = wordDocument();

            // Act
            DocumentEditorResponse response = helper.buildEditorResponse(organizationId, document, "docx", user,
                    DocumentEditorMode.EDIT);

            // Assert
            Map<String, Object> editorPart = (Map<String, Object>) response.config().get("editorConfig");
            assertThat(editorPart).containsEntry("mode", "edit").containsEntry("lang", "tr")
                    .containsEntry("callbackUrl", "http://oba-api.test/documents/integrations/euro-office/"
                            + organizationId + "/" + document.getId() + "/callback");
            assertThat((Map<String, Object>) editorPart.get("user")).containsEntry("id", user.getId().toString())
                    .containsEntry("name", "Ayse Yilmaz");
            assertThat((Map<String, Object>) editorPart.get("customization")).containsEntry("forcesave", false)
                    .containsEntry("autosave", true);
        }

        @Test
        @DisplayName("Viewing an Excel file opens a cell document read-only")
        @SuppressWarnings("unchecked")
        void viewExcel_isReadOnlyCellDocument() {
            // Arrange
            Document document = wordDocument();
            document.setFileName("Budget.xlsx");

            // Act
            DocumentEditorResponse response = helper.buildEditorResponse(organizationId, document, "xlsx", user,
                    DocumentEditorMode.VIEW);

            // Assert
            Map<String, Object> documentPart = (Map<String, Object>) response.config().get("document");
            Map<String, Object> editorPart = (Map<String, Object>) response.config().get("editorConfig");
            assertThat(response.config()).containsEntry("documentType", "cell");
            assertThat((Map<String, Object>) documentPart.get("permissions")).containsEntry("edit", false);
            assertThat(editorPart).containsEntry("mode", "view");
        }

        @Test
        @DisplayName("A caller without a name appears by email, in English when no Dutch or Turkish is preferred")
        @SuppressWarnings("unchecked")
        void callerWithoutName_appearsByEmailInEnglish() {
            // Arrange
            user.setProfile(UserProfile.builder().userPreferredLanguage(UserPreferredLanguage.DEUTSCH).build());

            // Act
            DocumentEditorResponse response = helper.buildEditorResponse(organizationId, wordDocument(), "docx",
                    user, DocumentEditorMode.EDIT);

            // Assert
            Map<String, Object> editorPart = (Map<String, Object>) response.config().get("editorConfig");
            assertThat(editorPart).containsEntry("lang", "en");
            assertThat((Map<String, Object>) editorPart.get("user")).containsEntry("name", "ayse@example.test");
        }

        @Test
        @DisplayName("The token signs the whole config with the shared secret, so the editor server trusts it")
        @SuppressWarnings("unchecked")
        void config_carriesATokenOverTheWholeConfig() {
            // Arrange
            Document document = wordDocument();

            // Act
            DocumentEditorResponse response = helper.buildEditorResponse(organizationId, document, "docx", user,
                    DocumentEditorMode.EDIT);

            // Assert
            String token = (String) response.config().get("token");
            Map<String, Object> claims = jwtHelper.readVerifiedClaims(token).orElseThrow();
            assertThat(claims).containsEntry("documentType", "word").containsKeys("document", "editorConfig");
            assertThat((Map<String, Object>) claims.get("document")).containsEntry("key", BLOB_KEY);
        }
    }
}
