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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderCreateRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderRenameRequest;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;
import com.korur.oba.shrine.document.mapper.folder.DocumentFolderMapper;
import com.korur.oba.shrine.document.repository.folder.DocumentFolderRepository;
import com.korur.oba.shrine.document.validator.folder.DocumentFolderValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

/**
 * Purpose:
 * Proves that a folder create checks Otak write access, the parent and the name in order, saves the trimmed
 * name with the caller, and answers 403, 404 or 409 without saving.
 *
 * Bigger picture:
 * The folder service is the only write path of folders, so these rules hold for every client.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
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
    private OrganizationAccessService organizationAccessService;

    @Mock
    private LoggingService loggingService;

    @Captor
    private ArgumentCaptor<DocumentFolder> folderCaptor;

    private DocumentFolderServiceImpl service;

    private User user;

    /**
     * Purpose:
     * Builds the service on its mocks and a caller with an id.
     *
     * Bigger picture:
     * Every test starts from a fresh service and caller.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @BeforeEach
    void setUp() {
        service = new DocumentFolderServiceImpl(documentFolderRepository, documentFolderValidator,
                documentFolderMapper, organizationAccessService, loggingService);
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    /**
     * Purpose:
     * Builds a folder of the organization as the repository returns it after a save.
     *
     * Bigger picture:
     * Lets a test control what the mapper receives.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param id       the folder id
     * @param parentId the parent, or null for the root
     * @param name     the name
     * @return the folder
     */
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

    /**
     * Purpose:
     * Makes the save return the folder it was given.
     *
     * Bigger picture:
     * Lets a test inspect the folder the service built.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    private void expectSaveReturnsArgument() {
        when(documentFolderRepository.saveAndFlush(any(DocumentFolder.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * Purpose:
     * Groups the tests of creating a folder.
     *
     * Bigger picture:
     * A create is the first write a folder sees, so its checks decide what the library may hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Create a folder")
    class Create {

        /**
         * Purpose:
         * Proves that a create checks the role and app that writing a relation needs in Otak.
         *
         * Bigger picture:
         * Folders have no grants of their own and follow the access of the relations they file.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that without Otak write access the create reads and writes nothing.
         *
         * Bigger picture:
         * A refused caller must not learn which parents or names exist.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a root folder skips the parent check and is saved trimmed with the caller as creator
         * and editor.
         *
         * Bigger picture:
         * Trimmed names keep sibling uniqueness meaningful and the audit fields name the caller.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a folder under a parent checks the parent first and then the name among its children.
         *
         * Bigger picture:
         * A name check under a parent that does not exist would answer the wrong error.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a missing or foreign parent answers DOC_NOT_003 and saves nothing.
         *
         * Bigger picture:
         * A folder must never hang under a parent of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a name a sibling holds answers DOC_STA_003 and saves nothing.
         *
         * Bigger picture:
         * Two siblings with one name would make the folder path ambiguous.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a name race stopped by the unique index answers DOC_STA_003.
         *
         * Bigger picture:
         * The loser of a race gets the same answer as a plain taken name, never 500.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that any other integrity failure of the save is re-thrown unchanged.
         *
         * Bigger picture:
         * Only the name index means a taken name; other failures must stay visible.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that the response is the mapped saved folder with a document count of zero.
         *
         * Bigger picture:
         * A new folder holds no documents, so no count query is needed.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

    /**
     * Purpose:
     * Groups the tests of renaming a folder.
     *
     * Bigger picture:
     * A rename changes only the name, so its checks guard sibling uniqueness and tenant isolation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Rename a folder")
    class Rename {

        /**
         * Purpose:
         * Proves that a rename checks the role and app that writing a relation needs in Otak.
         *
         * Bigger picture:
         * Folders have no grants of their own and follow the access of the relations they file.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that without Otak write access the rename reads and writes nothing.
         *
         * Bigger picture:
         * A refused caller must not learn which folders exist.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a missing or foreign folder answers DOC_NOT_003 and saves nothing.
         *
         * Bigger picture:
         * A folder of another organization must look the same as a missing one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that the name is trimmed, checked among the siblings leaving the folder out, and saved with
         * the caller as editor.
         *
         * Bigger picture:
         * A folder may keep its own name, and the audit field names the caller.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a name another sibling holds answers DOC_STA_003 and saves nothing.
         *
         * Bigger picture:
         * Two siblings with one name would make the folder path ambiguous.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a name race stopped by the unique index answers DOC_STA_003.
         *
         * Bigger picture:
         * The loser of a race gets the same answer as a plain taken name, never 500.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that the response carries the current direct document count of the folder.
         *
         * Bigger picture:
         * A rename leaves the documents in place, so the count must not reset.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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
}
