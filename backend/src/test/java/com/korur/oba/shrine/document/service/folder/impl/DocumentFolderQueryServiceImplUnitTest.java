package com.korur.oba.shrine.document.service.folder.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.document.dto.projection.folder.DocumentFolderCountProjection;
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
 * Proves that the folder query service checks Otak read access before it reads anything, hands
 * the folders and their document counts to the mapper, and reads one folder only through the
 * folder validator.
 *
 * Bigger picture:
 * The folder list feeds the whole document library, so a missed access check would expose every
 * folder of the organization, and a wrong count map would show wrong numbers on every row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
@ExtendWith(MockitoExtension.class)
class DocumentFolderQueryServiceImplUnitTest {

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
    private ArgumentCaptor<Map<UUID, Long>> countsCaptor;

    private DocumentFolderQueryServiceImpl service;

    private User user;

    /**
     * Purpose:
     * Builds the service with mocked collaborators and a caller with an id for every test.
     *
     * Bigger picture:
     * The mocks let each test choose what the repository, validator and mapper answer and check
     * which of them were called.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @BeforeEach
    void setUp() {
        service = new DocumentFolderQueryServiceImpl(documentFolderRepository, documentFolderValidator,
                documentFolderMapper, organizationAccessService, loggingService);
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    /**
     * Purpose:
     * Builds one row of the grouped document count query.
     *
     * Bigger picture:
     * Lets a test choose which folders hold documents and how many.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folderId      the folder the documents are filed in
     * @param documentCount the number of documents filed directly in it
     * @return the count row
     */
    private DocumentFolderCountProjection count(UUID folderId, long documentCount) {
        return new DocumentFolderCountProjection() {
            @Override
            public UUID getFolderId() {
                return folderId;
            }

            @Override
            public long getDocumentCount() {
                return documentCount;
            }
        };
    }

    /**
     * Purpose:
     * Groups the tests of listing the folders of an organization.
     *
     * Bigger picture:
     * This is the read behind the folder list endpoint.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("List the folders of an organization")
    class ListFolders {

        /**
         * Purpose:
         * Proves that listing folders checks the role that reading a relation needs, with Otak access.
         *
         * Bigger picture:
         * Folders have no grants of their own, so the relation read check is what keeps a user without
         * Otak access out of the library.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("Reading folders needs the role that reading a relation needs, with Otak access")
        void list_checksOtakReadAccess() {
            // Arrange
            when(documentFolderRepository.findAllOfOrganization(organizationId)).thenReturn(List.of());
            when(documentFolderRepository.countDocumentsPerFolder(organizationId)).thenReturn(List.of());
            when(documentFolderMapper.toListResponses(any(), anyMap())).thenReturn(List.of());

            // Act
            service.list(user, organizationId);

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.READ), App.OTAK);
        }

        /**
         * Purpose:
         * Proves that a refused access check stops the list before any folder or count is read.
         *
         * Bigger picture:
         * Reading before the check would spend queries on a caller who may see nothing, and could leak
         * data through a later fault.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("Without Otak access nothing is read")
        void accessRefused_readsNothing() {
            // Arrange
            when(organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.READ), App.OTAK))
                    .thenThrow(mock(ForbiddenException.class));

            // Act and assert
            assertThatThrownBy(() -> service.list(user, organizationId)).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(documentFolderRepository, documentFolderMapper);
        }

        /**
         * Purpose:
         * Proves that the folders and every count row of the organization reach the mapper unchanged,
         * and that the mapper responses are returned as they are.
         *
         * Bigger picture:
         * A count lost between the query and the mapper would show a wrong number on a folder row.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("The folders and their document counts of the organization go to the mapper")
        void foldersWithCounts_passedToMapperAndResponsesReturned() {
            // Arrange
            DocumentFolder folder = DocumentFolder.builder().name("Contracts").build();
            folder.setId(UUID.randomUUID());
            List<DocumentFolder> folders = List.of(folder);
            UUID otherFolderId = UUID.randomUUID();
            when(documentFolderRepository.findAllOfOrganization(organizationId)).thenReturn(folders);
            when(documentFolderRepository.countDocumentsPerFolder(organizationId))
                    .thenReturn(List.of(count(folder.getId(), 3L), count(otherFolderId, 1L)));
            DocumentFolderResponse response = DocumentFolderResponse.builder().name("Contracts").build();
            when(documentFolderMapper.toListResponses(any(), anyMap())).thenReturn(List.of(response));

            // Act
            List<DocumentFolderResponse> responses = service.list(user, organizationId);

            // Assert
            verify(documentFolderMapper).toListResponses(any(), countsCaptor.capture());
            assertThat(countsCaptor.getValue()).containsEntry(folder.getId(), 3L).containsEntry(otherFolderId, 1L)
                    .hasSize(2);
            verify(documentFolderMapper).toListResponses(folders, countsCaptor.getValue());
            assertThat(responses).containsExactly(response);
        }
    }

    /**
     * Purpose:
     * Groups the tests of reading one folder entity for other services.
     *
     * Bigger picture:
     * Other services of the document domain reach a folder only through this read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Read one folder entity")
    class GetEntity {

        /**
         * Purpose:
         * Proves that a folder the validator finds is returned as the same entity.
         *
         * Bigger picture:
         * Callers change the returned entity inside their transaction, so it must be the managed one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder of the organization is returned")
        void folderOfOrganization_returnsIt() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolder folder = DocumentFolder.builder().build();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId)).thenReturn(folder);

            // Act
            DocumentFolder found = service.getEntity(organizationId, folderId);

            // Assert
            assertThat(found).isSameAs(folder);
        }

        /**
         * Purpose:
         * Proves that a folder the validator does not find surfaces as not found.
         *
         * Bigger picture:
         * A folder of another organization must look the same as a missing one to every caller.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A missing or foreign folder answers DOC_NOT_003")
        void folderNotFound_throwsNotFound() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderValidator.ensureFolderExists(organizationId, folderId))
                    .thenThrow(new NotFoundException(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND));

            // Act and assert
            assertThatThrownBy(() -> service.getEntity(organizationId, folderId))
                    .isInstanceOf(NotFoundException.class);
        }
    }
}
