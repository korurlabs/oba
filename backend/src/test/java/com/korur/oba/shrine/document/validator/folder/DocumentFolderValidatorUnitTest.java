package com.korur.oba.shrine.document.validator.folder;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;
import com.korur.oba.shrine.document.repository.folder.DocumentFolderRepository;

@ExtendWith(MockitoExtension.class)
class DocumentFolderValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DocumentFolderRepository documentFolderRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DocumentFolderValidator validator;

    @Nested
    @DisplayName("Ensure a folder exists in the organization")
    class EnsureFolderExists {

        @Test
        @DisplayName("A folder of the organization is returned as it is")
        void folderOfOrganization_returnsIt() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolder folder = DocumentFolder.builder().id(folderId).organizationId(organizationId).build();
            when(documentFolderRepository.findByIdAndOrganizationId(folderId, organizationId))
                    .thenReturn(Optional.of(folder));

            // Act
            DocumentFolder found = validator.ensureFolderExists(organizationId, folderId);

            // Assert
            assertThat(found).isSameAs(folder);
        }

        @Test
        @DisplayName("A missing folder, or a folder of another organization, answers DOC_NOT_003")
        void folderMissingOrOfAnotherOrganization_throwsNotFound() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderRepository.findByIdAndOrganizationId(folderId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and assert
            assertThatThrownBy(() -> validator.ensureFolderExists(organizationId, folderId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainDocumentError.NOT_DOCUMENT_FOLDER_FOUND.getCode());
                        assertThat(exception.getErrorCode()).isEqualTo("DOC_NOT_003");
                    });
        }
    }
}
