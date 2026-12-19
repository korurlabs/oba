package com.korur.oba.shrine.document.validator.document;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;
import com.korur.oba.shrine.document.repository.document.DocumentRepository;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Proves the editor checks of the document validator: the editor must be configured, and only a
 * stored Word or Excel file within the size limit opens in it.
 *
 * Bigger picture:
 * These checks decide the 409 and 422 answers of GET /documents/{documentId}/editor.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
@ExtendWith(MockitoExtension.class)
class DocumentValidatorEditorUnitTest {

    private static final long LIMIT = 100L * 1024 * 1024;

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DocumentValidator validator;

    private static Document storedFile(String fileName, Long fileSize) {
        return Document.builder().id(UUID.randomUUID()).kind(DocumentKind.FILE).fileName(fileName)
                .fileSize(fileSize).fileBlobUrl("https://blob.example.test/documents/" + UUID.randomUUID())
                .build();
    }

    @Nested
    @DisplayName("Ensure the editor is configured")
    class EnsureEditorConfigured {

        @Test
        @DisplayName("Without a secret the editor is not available")
        void missingSecret_throwsConflict() {
            // Arrange
            EuroOfficeProperties properties = new EuroOfficeProperties();
            properties.setPublicUrl("https://otak.example.test/office");
            properties.setInternalUrl("http://euro-office.test");
            properties.setBackendUrl("http://oba-api.test");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureEditorConfigured(UUID.randomUUID(), properties))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.STA_DOCUMENT_EDITOR_NOT_CONFIGURED.getCode());
        }

        @Test
        @DisplayName("With every address and a long enough secret the editor is available")
        void fullyConfigured_passes() {
            // Arrange
            EuroOfficeProperties properties = new EuroOfficeProperties();
            properties.setPublicUrl("https://otak.example.test/office");
            properties.setInternalUrl("http://euro-office.test");
            properties.setBackendUrl("http://oba-api.test");
            properties.setJwtSecret("a-shared-secret-of-at-least-32-bytes");

            // Act and assert
            assertThatCode(() -> validator.ensureEditorConfigured(UUID.randomUUID(), properties))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Ensure the document opens in the editor")
    class EnsureEditableInOffice {

        @Test
        @DisplayName("A Word or Excel file of exactly the size limit opens")
        void wordAndExcelAtTheLimit_pass() {
            // Act and assert
            assertThatCode(() -> validator.ensureEditableInOffice(storedFile("a.docx", LIMIT), "docx", LIMIT))
                    .doesNotThrowAnyException();
            assertThatCode(() -> validator.ensureEditableInOffice(storedFile("a.xlsx", 1L), "xlsx", LIMIT))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One byte over the size limit is refused")
        void overTheLimit_throwsNotEditable() {
            // Act and assert
            assertNotEditable(storedFile("a.docx", LIMIT + 1), "docx");
        }

        @Test
        @DisplayName("Another format, such as a PDF or a PowerPoint file, is refused")
        void otherFormat_throwsNotEditable() {
            // Act and assert
            assertNotEditable(storedFile("a.pdf", 1L), "pdf");
            assertNotEditable(storedFile("a.pptx", 1L), "pptx");
            assertNotEditable(storedFile("a", 1L), "");
        }

        @Test
        @DisplayName("An HTML document, or a file document without a stored file or size, is refused")
        void noStoredFile_throwsNotEditable() {
            // Arrange
            Document html = Document.builder().id(UUID.randomUUID()).kind(DocumentKind.HTML).build();
            Document withoutBlob = storedFile("a.docx", 1L);
            withoutBlob.setFileBlobUrl(null);
            Document withoutSize = storedFile("a.docx", null);

            // Act and assert
            assertNotEditable(html, "");
            assertNotEditable(withoutBlob, "docx");
            assertNotEditable(withoutSize, "docx");
        }

        private void assertNotEditable(Document document, String fileType) {
            assertThatThrownBy(() -> validator.ensureEditableInOffice(document, fileType, LIMIT))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_DOCUMENT_NOT_EDITABLE.getCode());
        }
    }

    @Nested
    @DisplayName("Ensure an edited file belongs to the stored version")
    class EnsureCurrentFileVersion {

        @Test
        @DisplayName("The key of the stored file passes")
        void sameKey_passes() {
            // Act and assert
            assertThatCode(() -> validator.ensureCurrentFileVersion(UUID.randomUUID(), "k1", "k1"))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Another key, or none, is an older version and is refused")
        void otherOrMissingKey_throwsConflict() {
            // Act and assert
            assertThatThrownBy(() -> validator.ensureCurrentFileVersion(UUID.randomUUID(), "k2", "k1"))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.STA_DOCUMENT_EDITED_FILE_STALE.getCode());
            assertThatThrownBy(() -> validator.ensureCurrentFileVersion(UUID.randomUUID(), "", null))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Nested
    @DisplayName("Ensure the last editor is a member")
    class EnsureLastEditorKnown {

        private final UUID organizationId = UUID.randomUUID();

        @Test
        @DisplayName("The first listed editor is the last editor when that editor is a member")
        void memberIds_returnsTheFirst() {
            // Arrange
            UUID lastEditor = UUID.randomUUID();
            when(organizationMemberQueryService.findMember(organizationId, lastEditor))
                    .thenReturn(Optional.of(mock(OrganizationMember.class)));

            // Act
            UUID found = validator.ensureLastEditorKnown(organizationId, UUID.randomUUID(),
                    List.of(lastEditor.toString(), UUID.randomUUID().toString()));

            // Assert
            assertThat(found).isEqualTo(lastEditor);
        }

        @Test
        @DisplayName("No editor, or one that is not a member id, is refused without a member lookup")
        void missingOrForeignEditor_throwsValidation() {
            // Act and assert
            assertThatThrownBy(() -> validator.ensureLastEditorKnown(organizationId, UUID.randomUUID(), List.of()))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_DOCUMENT_EDITOR_UNKNOWN.getCode());
            assertThatThrownBy(() -> validator.ensureLastEditorKnown(organizationId, UUID.randomUUID(), null))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.ensureLastEditorKnown(organizationId, UUID.randomUUID(),
                    List.of("uid-1")))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(organizationMemberQueryService);
        }

        @Test
        @DisplayName("A well-formed id of someone who is not a member of the organization is refused")
        void editorNotMemberOfTheOrganization_throwsValidation() {
            // Arrange
            UUID outsider = UUID.randomUUID();
            when(organizationMemberQueryService.findMember(organizationId, outsider)).thenReturn(Optional.empty());

            // Act and assert
            assertThatThrownBy(() -> validator.ensureLastEditorKnown(organizationId, UUID.randomUUID(),
                    List.of(outsider.toString())))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainDocumentError.VAL_DOCUMENT_EDITOR_UNKNOWN.getCode());
        }
    }
}
