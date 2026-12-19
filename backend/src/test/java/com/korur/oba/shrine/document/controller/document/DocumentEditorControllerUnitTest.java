package com.korur.oba.shrine.document.controller.document;

// 1. Framework-level
import org.springframework.core.io.InputStreamResource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.eurooffice.dto.EuroOfficeCallback;
import com.korur.oba.connect.eurooffice.dto.EuroOfficeCallbackAnswer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.document.dto.internal.DocumentEditorFileInternal;
import com.korur.oba.shrine.document.enums.document.DocumentEditorSaveOutcome;
import com.korur.oba.shrine.document.service.document.DocumentQueryService;
import com.korur.oba.shrine.document.service.document.DocumentService;

/**
 * Purpose:
 * Proves the path, the missing role check and the raw file answer of the editor server's download.
 *
 * Bigger picture:
 * The editor config names this path as the document's url, and the editor's security chain, not a role,
 * opens it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
@ExtendWith(MockitoExtension.class)
class DocumentEditorControllerUnitTest {

    private static final String WORD_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    @Mock
    private DocumentQueryService documentQueryService;

    @Mock
    private DocumentService documentService;

    @Mock
    private LoggingService loggingService;

    private DocumentEditorController controller;

    @BeforeEach
    void setUp() {
        controller = new DocumentEditorController(documentQueryService, documentService, loggingService);
    }

    @Nested
    @DisplayName("Download a document file for the editor")
    class DownloadFileForEditor {

        @Test
        @DisplayName("The download lives under the editor's integration path and carries no role check")
        void handler_isOnTheIntegrationPathWithoutRoleCheck() throws Exception {
            // Arrange
            Method handler = DocumentEditorController.class.getMethod("downloadFileForEditor", UUID.class,
                    UUID.class);

            // Act
            RequestMapping classMapping = DocumentEditorController.class.getAnnotation(RequestMapping.class);
            GetMapping methodMapping = handler.getAnnotation(GetMapping.class);

            // Assert
            assertThat(classMapping.value()).containsExactly("/documents/integrations/euro-office");
            assertThat(methodMapping.value()).containsExactly("/{organizationId}/{documentId}/file");
            assertThat(handler.getAnnotation(RequiredUserAccess.class)).isNull();
        }

        @Test
        @DisplayName("The stored file is streamed raw with its media type, stored length and no caching")
        void storedFile_isStreamedRaw() throws Exception {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID documentId = UUID.randomUUID();
            InputStream stored = new ByteArrayInputStream(new byte[]{1, 2, 3, 4});
            when(documentQueryService.readFileForEditor(organizationId, documentId))
                    .thenReturn(new DocumentEditorFileInternal(WORD_TYPE, 4L, stored));

            // Act
            ResponseEntity<InputStreamResource> response = controller.downloadFileForEditor(organizationId,
                    documentId);

            // Assert
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().getInputStream()).isSameAs(stored);
            assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.parseMediaType(WORD_TYPE));
            assertThat(response.getHeaders().getContentLength()).isEqualTo(4L);
            assertThat(response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        }
    }

    @Nested
    @DisplayName("Answer a save callback of the editor")
    class SaveEditedFile {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID documentId = UUID.randomUUID();
        private final Map<String, Object> payload = Map.of("key", "k1", "status", 2L,
                "url", "https://otak.example.test/office/cache/files/k1/output.docx", "users", List.of("u1"));

        @Test
        @DisplayName("The callback lives under the editor's integration path and carries no role check")
        void handler_isOnTheIntegrationPathWithoutRoleCheck() throws Exception {
            // Arrange
            Method handler = DocumentEditorController.class.getMethod("saveEditedFile", UUID.class, UUID.class,
                    Map.class);

            // Act
            PostMapping methodMapping = handler.getAnnotation(PostMapping.class);

            // Assert
            assertThat(methodMapping.value()).containsExactly("/{organizationId}/{documentId}/callback");
            assertThat(handler.getAnnotation(RequiredUserAccess.class)).isNull();
        }

        @Test
        @DisplayName("A handled callback is answered error 0, with the signed payload passed on as the callback")
        void handled_answersErrorZero() {
            // Arrange
            EuroOfficeCallback expected = new EuroOfficeCallback("k1", 2,
                    "https://otak.example.test/office/cache/files/k1/output.docx", List.of("u1"), null);
            when(documentService.saveEditedFile(organizationId, documentId, expected))
                    .thenReturn(DocumentEditorSaveOutcome.SAVED);

            // Act
            ResponseEntity<EuroOfficeCallbackAnswer> response = controller.saveEditedFile(organizationId,
                    documentId, payload);

            // Assert
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isEqualTo(new EuroOfficeCallbackAnswer(0));
        }

        @Test
        @DisplayName("A failed save is answered error 1, so the editor server keeps the changes")
        void failed_answersErrorOne() {
            // Arrange
            when(documentService.saveEditedFile(eq(organizationId), eq(documentId), any(EuroOfficeCallback.class)))
                    .thenReturn(DocumentEditorSaveOutcome.FAILED);

            // Act
            ResponseEntity<EuroOfficeCallbackAnswer> response = controller.saveEditedFile(organizationId,
                    documentId, payload);

            // Assert
            assertThat(response.getBody()).isEqualTo(new EuroOfficeCallbackAnswer(1));
        }
    }
}
