package com.korur.oba.shrine.document.controller.folder;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.document.constant.controller.folder.DocumentFolderControllerResponseConstant;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderCreateRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderMoveRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderRenameRequest;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.service.folder.DocumentFolderService;
import com.korur.oba.shrine.document.service.folder.DocumentFolderQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

@ExtendWith(MockitoExtension.class)
class DocumentFolderControllerUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DocumentFolderQueryService documentFolderQueryService;

    @Mock
    private DocumentFolderService documentFolderService;

    private DocumentFolderController controller;

    private User user;

    @BeforeEach
    void setUp() {
        controller = new DocumentFolderController(documentFolderQueryService, documentFolderService,
                new LoggingService());
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    @Nested
    @DisplayName("Serve the folder endpoints")
    class Endpoints {

        @Test
        @DisplayName("The controller is served under the shrine path /document-folders")
        void controller_servesTheDocumentFoldersPath() {
            // Act
            RequestMapping mapping = DocumentFolderController.class.getAnnotation(RequestMapping.class);

            // Assert
            assertThat(mapping.value()).containsExactly("/document-folders");
        }

        @Test
        @DisplayName("The list endpoint is a GET that needs the MEMBER role, so a GUEST is refused")
        void listHandler_isAGetForMembersAndUp() throws NoSuchMethodException {
            // Arrange
            Method handler = DocumentFolderController.class.getMethod("listDocumentFolders", User.class, UUID.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            assertThat(handler.isAnnotationPresent(GetMapping.class)).isTrue();
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.MEMBER);
        }

        @Test
        @DisplayName("Create is a POST that needs the MEMBER role, so a GUEST is refused")
        void createHandler_isAPostForMembersAndUp() throws NoSuchMethodException {
            // Arrange
            Method handler = DocumentFolderController.class.getMethod("createDocumentFolder", User.class, UUID.class,
                    DocumentFolderCreateRequest.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            assertThat(handler.isAnnotationPresent(PostMapping.class)).isTrue();
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.MEMBER);
        }

        @Test
        @DisplayName("Rename is a PUT on /{folderId} that needs the MEMBER role, so a GUEST is refused")
        void renameHandler_isAPutForMembersAndUp() throws NoSuchMethodException {
            // Arrange
            Method handler = DocumentFolderController.class.getMethod("renameDocumentFolder", User.class, UUID.class,
                    UUID.class, DocumentFolderRenameRequest.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            PutMapping mapping = handler.getAnnotation(PutMapping.class);
            assertThat(mapping).isNotNull();
            assertThat(mapping.value()).containsExactly("/{folderId}");
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.MEMBER);
        }

        @Test
        @DisplayName("Move is a PATCH on /{folderId}/parent that needs the MEMBER role, so a GUEST is refused")
        void moveHandler_isAPatchForMembersAndUp() throws NoSuchMethodException {
            // Arrange
            Method handler = DocumentFolderController.class.getMethod("moveDocumentFolder", User.class, UUID.class,
                    UUID.class, DocumentFolderMoveRequest.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            PatchMapping mapping = handler.getAnnotation(PatchMapping.class);
            assertThat(mapping).isNotNull();
            assertThat(mapping.value()).containsExactly("/{folderId}/parent");
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.MEMBER);
        }

        @Test
        @DisplayName("Delete is a DELETE on /{folderId} that needs the MEMBER role, so a GUEST is refused")
        void deleteHandler_isADeleteForMembersAndUp() throws NoSuchMethodException {
            // Arrange
            Method handler = DocumentFolderController.class.getMethod("deleteDocumentFolder", User.class, UUID.class,
                    UUID.class);

            // Act
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);

            // Assert
            DeleteMapping mapping = handler.getAnnotation(DeleteMapping.class);
            assertThat(mapping).isNotNull();
            assertThat(mapping.value()).containsExactly("/{folderId}");
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.MEMBER);
        }
    }

    @Nested
    @DisplayName("List document folders")
    class ListDocumentFolders {

        @Test
        @DisplayName("The folders of the organization header are returned with 200")
        void listDocumentFolders_delegatesAndReturns200() {
            // Arrange
            DocumentFolderResponse folder = mock(DocumentFolderResponse.class);
            when(documentFolderQueryService.list(user, organizationId)).thenReturn(List.of(folder));

            // Act
            ResponseEntity<CustomResponse<List<DocumentFolderResponse>>> response =
                    controller.listDocumentFolders(user, organizationId);

            // Assert
            verify(documentFolderQueryService).list(user, organizationId);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().message())
                    .isEqualTo(DocumentFolderControllerResponseConstant.RESPONSE_FOLDER_LIST_RETRIEVED);
            assertThat(response.getBody().data()).containsExactly(folder);
        }
    }

    @Nested
    @DisplayName("Create a document folder")
    class CreateDocumentFolder {

        @Test
        @DisplayName("The created folder is returned with 201 and the created message")
        void createDocumentFolder_delegatesAndReturns201() {
            // Arrange
            DocumentFolderCreateRequest request = new DocumentFolderCreateRequest("Contracts", null);
            DocumentFolderResponse folder = DocumentFolderResponse.builder().id(UUID.randomUUID())
                    .name("Contracts").build();
            when(documentFolderService.create(organizationId, user, request)).thenReturn(folder);

            // Act
            ResponseEntity<CustomResponse<DocumentFolderResponse>> response =
                    controller.createDocumentFolder(user, organizationId, request);

            // Assert
            verify(documentFolderService).create(organizationId, user, request);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(response.getBody().message())
                    .isEqualTo(DocumentFolderControllerResponseConstant.RESPONSE_FOLDER_CREATED);
            assertThat(response.getBody().data()).isSameAs(folder);
        }
    }

    @Nested
    @DisplayName("Rename a document folder")
    class RenameDocumentFolder {

        @Test
        @DisplayName("The renamed folder is returned with 200 and the renamed message")
        void renameDocumentFolder_delegatesAndReturns200() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolderRenameRequest request = new DocumentFolderRenameRequest("Signed contracts");
            DocumentFolderResponse folder = DocumentFolderResponse.builder().id(folderId)
                    .name("Signed contracts").build();
            when(documentFolderService.rename(organizationId, user, folderId, request)).thenReturn(folder);

            // Act
            ResponseEntity<CustomResponse<DocumentFolderResponse>> response =
                    controller.renameDocumentFolder(user, organizationId, folderId, request);

            // Assert
            verify(documentFolderService).rename(organizationId, user, folderId, request);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().message())
                    .isEqualTo(DocumentFolderControllerResponseConstant.RESPONSE_FOLDER_RENAMED);
            assertThat(response.getBody().data()).isSameAs(folder);
        }
    }

    @Nested
    @DisplayName("Move a document folder")
    class MoveDocumentFolder {

        @Test
        @DisplayName("The moved folder is returned with 200 and the moved message")
        void moveDocumentFolder_delegatesAndReturns200() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolderMoveRequest request = new DocumentFolderMoveRequest(UUID.randomUUID());
            DocumentFolderResponse folder = DocumentFolderResponse.builder().id(folderId).name("Contracts").build();
            when(documentFolderService.move(organizationId, user, folderId, request)).thenReturn(folder);

            // Act
            ResponseEntity<CustomResponse<DocumentFolderResponse>> response =
                    controller.moveDocumentFolder(user, organizationId, folderId, request);

            // Assert
            verify(documentFolderService).move(organizationId, user, folderId, request);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody().message())
                    .isEqualTo(DocumentFolderControllerResponseConstant.RESPONSE_FOLDER_MOVED);
            assertThat(response.getBody().data()).isSameAs(folder);
        }
    }

    @Nested
    @DisplayName("Delete a document folder")
    class DeleteDocumentFolder {

        @Test
        @DisplayName("A deleted folder answers 204 with no body")
        void deleteDocumentFolder_delegatesAndReturns204() {
            // Arrange
            UUID folderId = UUID.randomUUID();

            // Act
            ResponseEntity<CustomResponse<Void>> response =
                    controller.deleteDocumentFolder(user, organizationId, folderId);

            // Assert
            verify(documentFolderService).delete(organizationId, user, folderId);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
            assertThat(response.getBody()).isNull();
        }
    }
}
