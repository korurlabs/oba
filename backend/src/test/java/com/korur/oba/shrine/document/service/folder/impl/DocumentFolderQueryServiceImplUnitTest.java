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

    @BeforeEach
    void setUp() {
        service = new DocumentFolderQueryServiceImpl(documentFolderRepository, documentFolderValidator,
                documentFolderMapper, organizationAccessService, loggingService);
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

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

    @Nested
    @DisplayName("List the folders of an organization")
    class ListFolders {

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

    @Nested
    @DisplayName("Read one folder entity")
    class GetEntity {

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
