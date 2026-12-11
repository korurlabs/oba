package com.korur.oba.shrine.document.service.folder.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderCreateRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderMoveRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderRenameRequest;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;
import com.korur.oba.shrine.document.mapper.folder.DocumentFolderMapper;
import com.korur.oba.shrine.document.repository.folder.DocumentFolderRepository;
import com.korur.oba.shrine.document.service.document.DocumentQueryService;
import com.korur.oba.shrine.document.validator.folder.DocumentFolderValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

@ExtendWith(MockitoExtension.class)
class DocumentFolderServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DocumentFolderRepository documentFolderRepository;

    @Mock
    private DocumentFolderValidator documentFolderValidator;

    @Mock
    private DocumentFolderMapper documentFolderMapper;

    @Mock
    private DocumentQueryService documentQueryService;

    @Mock
    private OrganizationAccessService organizationAccessService;

    @Mock
    private LoggingService loggingService;

    @Captor
    private ArgumentCaptor<DocumentFolder> folderCaptor;

    private DocumentFolderServiceImpl service;

    private User user;

    @BeforeEach
    void setUp() {
        service = new DocumentFolderServiceImpl(documentFolderRepository, documentFolderValidator,
                documentFolderMapper, documentQueryService, organizationAccessService, loggingService);
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    private DocumentFolder savedFolder(UUID id, UUID parentId, String name) {
        DocumentFolder folder = DocumentFolder.builder()
                .organizationId(organizationId)
                .parentId(parentId)
                .name(name)
                .createdById(user.getId())
                .updatedById(user.getId())
                .build();
        folder.setId(id);
        return folder;
    }

    private void expectSaveReturnsArgument() {
        when(documentFolderRepository.saveAndFlush(any(DocumentFolder.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Nested
    @DisplayName("Create a folder")
    class Create {

        @Test
        @DisplayName("Writing a folder needs the role that writing a relation needs, with Otak access")
        void create_checksOtakWriteAccess() {
            // Arrange
            expectSaveReturnsArgument();

            // Act
            service.create(organizationId, user, new DocumentFolderCreateRequest("Contracts", null));

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.WRITE), App.OTAK);
        }

        @Test
        @DisplayName("Without Otak write access nothing is read or written")
        void accessRefused_touchesNothing() {
            // Arrange
            when(organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.WRITE), App.OTAK))
                    .thenThrow(mock(ForbiddenException.class));

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user,
                    new DocumentFolderCreateRequest("Contracts", null))).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFolderRepository, documentFolderValidator, documentFolderMapper);
        }

        @Test
        @DisplayName("A folder at the root skips the parent check and is saved trimmed with the caller as creator")
        void rootFolder_savedTrimmedWithCaller() {
            // Arrange
            expectSaveReturnsArgument();

            // Act
            service.create(organizationId, user, new DocumentFolderCreateRequest("  Contracts  ", null));

            // Assert
            verify(documentFolderValidator, never()).ensureFolderExists(any(), any());
            verify(documentFolderValidator).ensureNameFree(organizationId, null, "Contracts", null);
            verify(documentFolderRepository).saveAndFlush(folderCaptor.capture());
            DocumentFolder saved = folderCaptor.getValue();
            assertThat(saved.getName()).isEqualTo("Contracts");
            assertThat(saved.getOrganizationId()).isEqualTo(organizationId);
            assertThat(saved.getParentId()).isNull();
            assertThat(saved.getCreatedById()).isEqualTo(user.getId());
            assertThat(saved.getUpdatedById()).isEqualTo(user.getId());
        }

        @Test
        @DisplayName("A folder under a parent checks the parent first, then the name among its children")
        void folderUnderParent_checksParentThenName() {
            // Arrange
            UUID parentId = UUID.randomUUID();
            expectSaveReturnsArgument();

            // Act
            service.create(organizationId, user, new DocumentFolderCreateRequest("2026", parentId));

            // Assert
            InOrder order = inOrder(documentFolderValidator, documentFolderRepository);
            order.verify(documentFolderValidator).ensureFolderExists(organizationId, parentId);
            order.verify(documentFolderValidator).ensureNameFree(organizationId, parentId, "2026", null);
            order.verify(documentFolderRepository).saveAndFlush(folderCaptor.capture());
            assertThat(folderCaptor.getValue().getParentId()).isEqualTo(parentId);
        }

        @Test
        @DisplayName("A missing or foreign parent answers DOC_NOT_003 and saves nothing")
        void parentMissing_throwsNotFoundAndSavesNothing() {
            // Arrange
            UUID parentId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, parentId))
                    .thenThrow(new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user,
                    new DocumentFolderCreateRequest("2026", parentId))).isInstanceOf(NotFoundException.class);
            verify(documentFolderRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A name a sibling holds answers DOC_STA_003 and saves nothing")
        void nameTaken_throwsConflictAndSavesNothing() {
            // Arrange
            doThrow(new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NAME_TAKEN))
                    .when(documentFolderValidator).ensureNameFree(organizationId, null, "Contracts", null);

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user,
                    new DocumentFolderCreateRequest("Contracts", null))).isInstanceOf(ConflictException.class);
            verify(documentFolderRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A name race that the unique index stops answers DOC_STA_003")
        void nameRaceOnSave_throwsConflict() {
            // Arrange
            DataIntegrityViolationException failure = new DataIntegrityViolationException("duplicate");
            when(documentFolderRepository.saveAndFlush(any(DocumentFolder.class))).thenThrow(failure);
            doThrow(new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NAME_TAKEN))
                    .when(documentFolderValidator).ensureNameFreeOnSave(failure, organizationId, null);

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user,
                    new DocumentFolderCreateRequest("Contracts", null))).isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("Any other integrity failure of the save is re-thrown")
        void otherIntegrityFailure_isRethrown() {
            // Arrange
            DataIntegrityViolationException failure = new DataIntegrityViolationException("fk");
            when(documentFolderRepository.saveAndFlush(any(DocumentFolder.class))).thenThrow(failure);

            // Act and assert
            assertThatThrownBy(() -> service.create(organizationId, user,
                    new DocumentFolderCreateRequest("Contracts", null))).isSameAs(failure);
        }

        @Test
        @DisplayName("The response is the mapped saved folder with a document count of zero")
        void create_returnsMappedFolderWithZeroDocuments() {
            // Arrange
            DocumentFolder saved = savedFolder(UUID.randomUUID(), null, "Contracts");
            when(documentFolderRepository.saveAndFlush(any(DocumentFolder.class))).thenReturn(saved);
            DocumentFolderResponse response = DocumentFolderResponse.builder().name("Contracts").build();
            when(documentFolderMapper.toResponse(saved, 0L)).thenReturn(response);

            // Act
            DocumentFolderResponse created = service.create(organizationId, user,
                    new DocumentFolderCreateRequest("Contracts", null));

            // Assert
            assertThat(created).isSameAs(response);
            verify(documentFolderRepository, never()).countDocumentsInFolder(any(), any());
        }
    }

    @Nested
    @DisplayName("Rename a folder")
    class Rename {

        @Test
        @DisplayName("Renaming needs the role that writing a relation needs, with Otak access")
        void rename_checksOtakWriteAccess() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Old"));
            expectSaveReturnsArgument();

            // Act
            service.rename(organizationId, user, folderId, new DocumentFolderRenameRequest("New"));

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.WRITE), App.OTAK);
        }

        @Test
        @DisplayName("Without Otak write access nothing is read or written")
        void accessRefused_touchesNothing() {
            // Arrange
            when(organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.WRITE), App.OTAK))
                    .thenThrow(mock(ForbiddenException.class));

            // Act and assert
            assertThatThrownBy(() -> service.rename(organizationId, user, UUID.randomUUID(),
                    new DocumentFolderRenameRequest("New"))).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFolderRepository, documentFolderValidator, documentFolderMapper);
        }

        @Test
        @DisplayName("A missing or foreign folder answers DOC_NOT_003 and saves nothing")
        void folderMissing_throwsNotFound() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenThrow(new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.rename(organizationId, user, folderId,
                    new DocumentFolderRenameRequest("New"))).isInstanceOf(NotFoundException.class);
            verify(documentFolderRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("The name is trimmed, checked among the siblings of the same parent leaving the folder out, and saved with the caller as editor")
        void rename_savesTrimmedNameKeepingParent() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID parentId = UUID.randomUUID();
            UUID creatorId = UUID.randomUUID();
            DocumentFolder folder = savedFolder(folderId, parentId, "Old");
            folder.setCreatedById(creatorId);
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);
            expectSaveReturnsArgument();

            // Act
            service.rename(organizationId, user, folderId, new DocumentFolderRenameRequest("  New  "));

            // Assert
            verify(documentFolderValidator).ensureNameFree(organizationId, parentId, "New", folderId);
            verify(documentFolderRepository).saveAndFlush(folderCaptor.capture());
            DocumentFolder saved = folderCaptor.getValue();
            assertThat(saved.getName()).isEqualTo("New");
            assertThat(saved.getParentId()).isEqualTo(parentId);
            assertThat(saved.getUpdatedById()).isEqualTo(user.getId());
            assertThat(saved.getCreatedById()).isEqualTo(creatorId);
        }

        @Test
        @DisplayName("A name another sibling holds answers DOC_STA_003 and saves nothing")
        void nameTaken_throwsConflictAndSavesNothing() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Old"));
            doThrow(new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NAME_TAKEN))
                    .when(documentFolderValidator).ensureNameFree(organizationId, null, "Taken", folderId);

            // Act and assert
            assertThatThrownBy(() -> service.rename(organizationId, user, folderId,
                    new DocumentFolderRenameRequest("Taken"))).isInstanceOf(ConflictException.class);
            verify(documentFolderRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A name race that the unique index stops answers DOC_STA_003")
        void nameRaceOnSave_throwsConflict() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Old"));
            DataIntegrityViolationException failure = new DataIntegrityViolationException("duplicate");
            when(documentFolderRepository.saveAndFlush(any(DocumentFolder.class))).thenThrow(failure);
            doThrow(new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NAME_TAKEN))
                    .when(documentFolderValidator).ensureNameFreeOnSave(failure, organizationId, null);

            // Act and assert
            assertThatThrownBy(() -> service.rename(organizationId, user, folderId,
                    new DocumentFolderRenameRequest("New"))).isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("The response carries the current direct document count of the folder")
        void rename_returnsMappedFolderWithItsDocumentCount() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolder folder = savedFolder(folderId, null, "Old");
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);
            when(documentFolderRepository.saveAndFlush(folder)).thenReturn(folder);
            when(documentFolderRepository.countDocumentsInFolder(organizationId, folderId)).thenReturn(5L);
            DocumentFolderResponse response = DocumentFolderResponse.builder().name("New").build();
            when(documentFolderMapper.toResponse(folder, 5L)).thenReturn(response);

            // Act
            DocumentFolderResponse renamed = service.rename(organizationId, user, folderId,
                    new DocumentFolderRenameRequest("New"));

            // Assert
            assertThat(renamed).isSameAs(response);
            verify(documentFolderMapper).toResponse(folder, 5L);
        }
    }

    @Nested
    @DisplayName("Move a folder")
    class Move {

        @Test
        @DisplayName("Moving needs the role that writing a relation needs, with Otak access")
        void move_checksOtakWriteAccess() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));
            expectSaveReturnsArgument();

            // Act
            service.move(organizationId, user, folderId, new DocumentFolderMoveRequest(null));

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.WRITE), App.OTAK);
        }

        @Test
        @DisplayName("Without Otak write access nothing is read, locked or written")
        void accessRefused_touchesNothing() {
            // Arrange
            when(organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.WRITE), App.OTAK))
                    .thenThrow(mock(ForbiddenException.class));

            // Act and assert
            assertThatThrownBy(() -> service.move(organizationId, user, UUID.randomUUID(),
                    new DocumentFolderMoveRequest(null))).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFolderRepository, documentFolderValidator, documentFolderMapper);
        }

        @Test
        @DisplayName("The tree is locked before the folder is looked up")
        void move_locksTreeBeforeLookup() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));
            expectSaveReturnsArgument();

            // Act
            service.move(organizationId, user, folderId, new DocumentFolderMoveRequest(null));

            // Assert
            InOrder order = inOrder(documentFolderRepository, documentFolderValidator);
            order.verify(documentFolderRepository).findAllOfOrganizationForUpdate(organizationId);
            order.verify(documentFolderValidator).ensureFolderExists(organizationId, folderId);
        }

        @Test
        @DisplayName("A missing or foreign folder answers DOC_NOT_003 and saves nothing")
        void folderMissing_throwsNotFound() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenThrow(new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.move(organizationId, user, folderId,
                    new DocumentFolderMoveRequest(null))).isInstanceOf(NotFoundException.class);
            verify(documentFolderRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A missing or foreign new parent answers DOC_NOT_003 and saves nothing")
        void parentMissing_throwsNotFound() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID parentId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));
            when(documentFolderValidator.ensureFolderExists(organizationId, parentId))
                    .thenThrow(new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.move(organizationId, user, folderId,
                    new DocumentFolderMoveRequest(parentId))).isInstanceOf(NotFoundException.class);
            verify(documentFolderValidator, never()).ensureFitsUnder(any(), any(), any(), any());
            verify(documentFolderRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A move to the root looks up no parent")
        void moveToRoot_looksUpNoParent() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, UUID.randomUUID(), "Contracts"));
            expectSaveReturnsArgument();

            // Act
            service.move(organizationId, user, folderId, new DocumentFolderMoveRequest(null));

            // Assert
            verify(documentFolderValidator).ensureFolderExists(organizationId, folderId);
            verify(documentFolderValidator, never()).ensureFolderExists(eq(organizationId), isNull());
            verify(documentFolderRepository).saveAndFlush(folderCaptor.capture());
            assertThat(folderCaptor.getValue().getParentId()).isNull();
        }

        @Test
        @DisplayName("The locked tree is the list the subtree check walks")
        void move_passesLockedTreeToSubtreeCheck() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID parentId = UUID.randomUUID();
            DocumentFolder folder = savedFolder(folderId, null, "Contracts");
            List<DocumentFolder> tree = List.of(folder, savedFolder(parentId, null, "Archive"));
            when(documentFolderRepository.findAllOfOrganizationForUpdate(organizationId)).thenReturn(tree);
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);
            expectSaveReturnsArgument();

            // Act
            service.move(organizationId, user, folderId, new DocumentFolderMoveRequest(parentId));

            // Assert
            verify(documentFolderValidator).ensureFitsUnder(organizationId, folder, parentId, tree);
        }

        @Test
        @DisplayName("A move into its own subtree answers DOC_VAL_006 and saves nothing")
        void intoOwnSubtree_throwsValidationAndSavesNothing() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID childId = UUID.randomUUID();
            DocumentFolder folder = savedFolder(folderId, null, "Contracts");
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);
            doThrow(new ValidationException(ExceptionDomainDocumentError.VAL_DOCUMENT_FOLDER_MOVE_INTO_OWN_SUBTREE))
                    .when(documentFolderValidator).ensureFitsUnder(any(), any(), any(), any());

            // Act and assert
            assertThatThrownBy(() -> service.move(organizationId, user, folderId,
                    new DocumentFolderMoveRequest(childId))).isInstanceOf(ValidationException.class);
            verify(documentFolderRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("A name taken under the new parent answers DOC_STA_003 and saves nothing")
        void nameTaken_throwsConflictAndSavesNothing() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));
            doThrow(new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NAME_TAKEN))
                    .when(documentFolderValidator).ensureFitsUnder(any(), any(), any(), any());

            // Act and assert
            assertThatThrownBy(() -> service.move(organizationId, user, folderId,
                    new DocumentFolderMoveRequest(null))).isInstanceOf(ConflictException.class);
            verify(documentFolderRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("The new parent and the caller as last editor are saved, the creator is kept")
        void move_savesNewParentAndEditor() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID parentId = UUID.randomUUID();
            UUID creatorId = UUID.randomUUID();
            DocumentFolder folder = savedFolder(folderId, null, "Contracts");
            folder.setCreatedById(creatorId);
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);
            expectSaveReturnsArgument();

            // Act
            service.move(organizationId, user, folderId, new DocumentFolderMoveRequest(parentId));

            // Assert
            verify(documentFolderRepository).saveAndFlush(folderCaptor.capture());
            DocumentFolder saved = folderCaptor.getValue();
            assertThat(saved.getParentId()).isEqualTo(parentId);
            assertThat(saved.getUpdatedById()).isEqualTo(user.getId());
            assertThat(saved.getCreatedById()).isEqualTo(creatorId);
            assertThat(saved.getName()).isEqualTo("Contracts");
        }

        @Test
        @DisplayName("A name race that the unique index stops answers DOC_STA_003")
        void nameRaceOnSave_throwsConflict() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID parentId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));
            DataIntegrityViolationException failure = new DataIntegrityViolationException("duplicate");
            when(documentFolderRepository.saveAndFlush(any(DocumentFolder.class))).thenThrow(failure);
            doThrow(new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NAME_TAKEN))
                    .when(documentFolderValidator).ensureNameFreeOnSave(failure, organizationId, parentId);

            // Act and assert
            assertThatThrownBy(() -> service.move(organizationId, user, folderId,
                    new DocumentFolderMoveRequest(parentId))).isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("Another integrity failure of the save is re-thrown")
        void otherIntegrityFailure_isRethrown() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));
            DataIntegrityViolationException failure = new DataIntegrityViolationException("other");
            when(documentFolderRepository.saveAndFlush(any(DocumentFolder.class))).thenThrow(failure);

            // Act and assert
            assertThatThrownBy(() -> service.move(organizationId, user, folderId,
                    new DocumentFolderMoveRequest(null))).isSameAs(failure);
        }

        @Test
        @DisplayName("The response carries the current direct document count of the moved folder")
        void move_returnsMappedFolderWithItsDocumentCount() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolder folder = savedFolder(folderId, null, "Contracts");
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);
            when(documentFolderRepository.saveAndFlush(folder)).thenReturn(folder);
            when(documentFolderRepository.countDocumentsInFolder(organizationId, folderId)).thenReturn(4L);
            DocumentFolderResponse response = DocumentFolderResponse.builder().name("Contracts").build();
            when(documentFolderMapper.toResponse(folder, 4L)).thenReturn(response);

            // Act
            DocumentFolderResponse moved = service.move(organizationId, user, folderId,
                    new DocumentFolderMoveRequest(null));

            // Assert
            assertThat(moved).isSameAs(response);
        }
    }

    @Nested
    @DisplayName("Delete a folder")
    class Delete {

        @Test
        @DisplayName("Deleting needs the role that writing a relation needs, with Otak access")
        void delete_checksOtakWriteAccess() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));

            // Act
            service.delete(organizationId, user, folderId);

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.WRITE), App.OTAK);
        }

        @Test
        @DisplayName("Without Otak write access nothing is read, locked or deleted")
        void accessRefused_touchesNothing() {
            // Arrange
            when(organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.WRITE), App.OTAK))
                    .thenThrow(mock(ForbiddenException.class));

            // Act and assert
            assertThatThrownBy(() -> service.delete(organizationId, user, UUID.randomUUID()))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFolderRepository, documentFolderValidator, documentQueryService);
        }

        @Test
        @DisplayName("The tree is locked before the folder is looked up")
        void delete_locksTreeBeforeLookup() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));

            // Act
            service.delete(organizationId, user, folderId);

            // Assert
            InOrder order = inOrder(documentFolderRepository, documentFolderValidator);
            order.verify(documentFolderRepository).findAllOfOrganizationForUpdate(organizationId);
            order.verify(documentFolderValidator).ensureFolderExists(organizationId, folderId);
        }

        @Test
        @DisplayName("A missing or foreign folder answers DOC_NOT_003 and deletes nothing")
        void folderMissing_throwsNotFound() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenThrow(new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.delete(organizationId, user, folderId))
                    .isInstanceOf(NotFoundException.class);
            verify(documentFolderRepository, never()).delete(any(DocumentFolder.class));
        }

        @Test
        @DisplayName("Whether the folder holds a document comes from the document query service and is passed to the validator")
        void delete_passesDocumentPresenceToValidator() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));
            when(documentQueryService.existsInFolder(organizationId, folderId)).thenReturn(true);

            // Act
            service.delete(organizationId, user, folderId);

            // Assert
            verify(documentFolderValidator).ensureFolderEmpty(organizationId, folderId, true);
        }

        @Test
        @DisplayName("A folder that is not empty answers DOC_STA_004 and is not deleted")
        void notEmpty_throwsConflictAndDeletesNothing() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenReturn(savedFolder(folderId, null, "Contracts"));
            doThrow(new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NOT_EMPTY))
                    .when(documentFolderValidator).ensureFolderEmpty(organizationId, folderId, false);

            // Act and assert
            assertThatThrownBy(() -> service.delete(organizationId, user, folderId))
                    .isInstanceOf(ConflictException.class);
            verify(documentFolderRepository, never()).delete(any(DocumentFolder.class));
            verify(documentFolderRepository, never()).flush();
        }

        @Test
        @DisplayName("An empty folder is deleted and flushed")
        void empty_deletesAndFlushes() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolder folder = savedFolder(folderId, null, "Contracts");
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);

            // Act
            service.delete(organizationId, user, folderId);

            // Assert
            InOrder order = inOrder(documentFolderRepository);
            order.verify(documentFolderRepository).delete(folder);
            order.verify(documentFolderRepository).flush();
        }

        @Test
        @DisplayName("A document or subfolder filed after the check, stopped by a foreign key, answers DOC_STA_004")
        void foreignKeyRace_throwsConflict() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolder folder = savedFolder(folderId, null, "Contracts");
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);
            DataIntegrityViolationException failure = new DataIntegrityViolationException("fk");
            doThrow(failure).when(documentFolderRepository).flush();
            doThrow(new ConflictException(ExceptionDomainDocumentError.STA_DOCUMENT_FOLDER_NOT_EMPTY))
                    .when(documentFolderValidator).ensureFolderEmptyOnDelete(failure, organizationId, folderId);

            // Act and assert
            assertThatThrownBy(() -> service.delete(organizationId, user, folderId))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("Another integrity failure of the delete is re-thrown")
        void otherIntegrityFailure_isRethrown() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolder folder = savedFolder(folderId, null, "Contracts");
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);
            DataIntegrityViolationException failure = new DataIntegrityViolationException("other");
            doThrow(failure).when(documentFolderRepository).flush();

            // Act and assert
            assertThatThrownBy(() -> service.delete(organizationId, user, folderId)).isSameAs(failure);
        }
    }
}
