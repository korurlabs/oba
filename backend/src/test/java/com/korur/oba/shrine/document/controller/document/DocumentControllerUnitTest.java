package com.korur.oba.shrine.document.controller.document;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.document.constant.controller.document.DocumentControllerResponseConstant;
import com.korur.oba.shrine.document.dto.request.document.DocumentAttachRequest;
import com.korur.oba.shrine.document.dto.request.document.DocumentQueryRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderAssignRequest;
import com.korur.oba.shrine.document.dto.response.document.DocumentDetailResponse;
import com.korur.oba.shrine.document.dto.response.document.DocumentEditorResponse;
import com.korur.oba.shrine.document.dto.response.document.DocumentListResponse;
import com.korur.oba.shrine.document.enums.document.DocumentEditorMode;
import com.korur.oba.shrine.document.service.document.DocumentQueryService;
import com.korur.oba.shrine.document.service.document.DocumentService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentResponse;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;

/**
 * Purpose:
 * Proves the paths, the roles and the delegation of the document controller.
 *
 * Bigger picture:
 * The web app, the oba CLI and the access coverage rely on these paths and roles.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
@ExtendWith(MockitoExtension.class)
class DocumentControllerUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DocumentService documentService;

    @Mock
    private DocumentQueryService documentQueryService;

    private DocumentController controller;

    private User user;

    @BeforeEach
    void setUp() {
        controller = new DocumentController(documentService, documentQueryService, new LoggingService());
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    /**
     * Purpose:
     * Proves that every handler, filing in a folder included, needs the MEMBER role and no method security.
     *
     * Bigger picture:
     * The owner of a document decides the rest, so the role is the only gate here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    void endpoints_everyHandlerRequiresMemberAndTheOwnerDecidesTheRest() {
        // Act
        List<Method> handlers = Arrays.stream(DocumentController.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .toList();

        // Assert
        assertThat(handlers).extracting(Method::getName).containsExactlyInAnyOrder("listDocuments",
                "createDocument", "getDocument", "updateDocument", "replaceDocumentFiles", "deleteDocument",
                "attachDocument", "assignDocumentFolder", "uploadDocumentFile", "getDocumentEditor");
        assertThat(handlers).allSatisfy(method -> {
            assertThat(method.isAnnotationPresent(PreAuthorize.class)).isFalse();
            RequiredUserAccess access = method.getAnnotation(RequiredUserAccess.class);
            assertThat(access).as(method.getName()).isNotNull();
            assertThat(access.value()).as(method.getName()).isEqualTo(OrganizationMemberRole.MEMBER);
        });
    }

    @Test
    void controller_servesTheShrineDocumentsPath() {
        assertThat(DocumentController.class.getAnnotation(RequestMapping.class).value())
                .containsExactly("/documents");
    }

    @Test
    void listDocuments_delegatesWithTheCallerAndReturns200() {
        // Arrange
        DocumentQueryRequest request = new DocumentQueryRequest();
        DocumentListResponse item = mock(DocumentListResponse.class);
        Page<DocumentListResponse> page = new PageImpl<>(List.of(item));
        when(documentQueryService.list(user, organizationId, request)).thenReturn(page);

        // Act
        ResponseEntity<CustomResponse<List<DocumentListResponse>>> response =
                controller.listDocuments(user, organizationId, request);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().message())
                .isEqualTo(DocumentControllerResponseConstant.RESPONSE_DOCUMENT_LIST_RETRIEVED);
        assertThat(response.getBody().data()).containsExactly(item);
    }

    @Test
    void attachDocument_passesTheParentAndReturns201() {
        // Arrange
        UUID documentId = UUID.randomUUID();
        UUID mailId = UUID.randomUUID();
        AttachmentResponse attachment = mock(AttachmentResponse.class);
        when(documentService.attachTo(user, organizationId, documentId, StorageEntityType.MAIL, mailId))
                .thenReturn(attachment);

        // Act
        ResponseEntity<CustomResponse<AttachmentResponse>> response = controller.attachDocument(user, organizationId,
                documentId, new DocumentAttachRequest(StorageEntityType.MAIL, mailId));

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().message())
                .isEqualTo(DocumentControllerResponseConstant.RESPONSE_DOCUMENT_ATTACHED);
        assertThat(response.getBody().data()).isSameAs(attachment);
    }

    /**
     * Purpose:
     * Proves that filing a document is a PATCH on /{documentId}/folder.
     *
     * Bigger picture:
     * Clients file documents through this exact path.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    void assignDocumentFolder_isAPatchOnTheDocumentFolderPath() throws NoSuchMethodException {
        // Act
        Method handler = DocumentController.class.getMethod("assignDocumentFolder", User.class, UUID.class,
                UUID.class, DocumentFolderAssignRequest.class);

        // Assert
        assertThat(handler.getAnnotation(PatchMapping.class).value()).containsExactly("/{documentId}/folder");
    }

    /**
     * Purpose:
     * Proves that filing delegates with the folder and returns the document with 200 and the filed message.
     *
     * Bigger picture:
     * Clients replace the document in their view with the one in the body.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Test
    void assignDocumentFolder_delegatesWithTheFolderAndReturns200() {
        // Arrange
        UUID documentId = UUID.randomUUID();
        DocumentFolderAssignRequest request = new DocumentFolderAssignRequest(UUID.randomUUID());
        DocumentDetailResponse detail = mock(DocumentDetailResponse.class);
        when(documentService.assignFolder(organizationId, user, documentId, request)).thenReturn(detail);

        // Act
        ResponseEntity<CustomResponse<DocumentDetailResponse>> response = controller.assignDocumentFolder(user,
                organizationId, documentId, request);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().message())
                .isEqualTo(DocumentControllerResponseConstant.RESPONSE_DOCUMENT_FOLDER_ASSIGNED);
        assertThat(response.getBody().data()).isSameAs(detail);
    }

    @Test
    void deleteDocument_delegatesAndReturns200() {
        // Arrange
        UUID documentId = UUID.randomUUID();

        // Act
        ResponseEntity<CustomResponse<Void>> response = controller.deleteDocument(user, organizationId, documentId);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(documentService).delete(organizationId, user, documentId);
    }

    /**
     * Purpose:
     * Proves that an upload delegates the folder, title and file and returns the document with 201.
     *
     * Bigger picture:
     * The CLI reads the id and download URL of the new document from the body.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    void uploadDocumentFile_delegatesAndReturns201() {
        // Arrange
        UUID folderId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[] {1});
        DocumentDetailResponse detail = mock(DocumentDetailResponse.class);
        when(documentService.upload(organizationId, user, folderId, "Offer", file)).thenReturn(detail);

        // Act
        ResponseEntity<CustomResponse<DocumentDetailResponse>> response = controller.uploadDocumentFile(user,
                organizationId, folderId, "Offer", file);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().message())
                .isEqualTo(DocumentControllerResponseConstant.RESPONSE_DOCUMENT_FILE_UPLOADED);
        assertThat(response.getBody().data()).isSameAs(detail);
    }

    @Test
    @DisplayName("The editor config is served under the document, opens for editing by default and returns 200")
    void getDocumentEditor_defaultsToEditAndReturns200() throws NoSuchMethodException {
        // Arrange
        UUID documentId = UUID.randomUUID();
        DocumentEditorResponse editor = DocumentEditorResponse.builder()
                .documentServerUrl("https://otak.example.test/office").build();
        when(documentQueryService.getEditor(user, organizationId, documentId, DocumentEditorMode.VIEW))
                .thenReturn(editor);
        Method handler = DocumentController.class.getMethod("getDocumentEditor", User.class, UUID.class,
                UUID.class, DocumentEditorMode.class);
        Parameter modeParameter = handler.getParameters()[3];

        // Act
        ResponseEntity<CustomResponse<DocumentEditorResponse>> response =
                controller.getDocumentEditor(user, organizationId, documentId, DocumentEditorMode.VIEW);

        // Assert
        assertThat(handler.getAnnotation(GetMapping.class).value()).containsExactly("/{documentId}/editor");
        assertThat(modeParameter.getAnnotation(RequestParam.class).defaultValue()).isEqualTo("EDIT");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().message())
                .isEqualTo(DocumentControllerResponseConstant.RESPONSE_DOCUMENT_EDITOR_RETRIEVED);
        assertThat(response.getBody().data()).isSameAs(editor);
    }
}
