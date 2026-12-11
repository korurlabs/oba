package com.korur.oba.shrine.document.validator.folder;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import org.hibernate.exception.ConstraintViolationException;

import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.folder.DocumentFolderConstant;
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

    @Nested
    @DisplayName("Ensure a folder name is free among its siblings")
    class EnsureNameFree {

        @Test
        @DisplayName("On create a name no sibling holds passes")
        void create_nameFree_passes() {
            // Arrange
            UUID parentId = UUID.randomUUID();
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCase(organizationId, parentId,
                    "Contracts")).thenReturn(false);

            // Act and assert
            assertThatCode(() -> validator.ensureNameFree(organizationId, parentId, "Contracts", null))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("On create a name a sibling holds answers DOC_STA_003")
        void create_nameTaken_throwsConflict() {
            // Arrange
            UUID parentId = UUID.randomUUID();
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCase(organizationId, parentId,
                    "Contracts")).thenReturn(true);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureNameFree(organizationId, parentId, "Contracts", null))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("DOC_STA_003"));
        }

        @Test
        @DisplayName("At the root level the parent is null in the lookup")
        void createAtRoot_looksUpWithNullParent() {
            // Arrange
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCase(organizationId, null,
                    "Archive")).thenReturn(true);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureNameFree(organizationId, null, "Archive", null))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("On rename the folder itself is left out, so it may keep its name or change its case")
        void rename_leavesOutTheFolderItself() {
            // Arrange
            UUID parentId = UUID.randomUUID();
            UUID folderId = UUID.randomUUID();
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(organizationId,
                    parentId, "contracts", folderId)).thenReturn(false);

            // Act and assert
            assertThatCode(() -> validator.ensureNameFree(organizationId, parentId, "contracts", folderId))
                    .doesNotThrowAnyException();
            verify(documentFolderRepository, never())
                    .existsByOrganizationIdAndParentIdAndNameIgnoreCase(any(), any(), any());
        }

        @Test
        @DisplayName("On rename a name another sibling holds answers DOC_STA_003")
        void rename_nameTakenByAnotherSibling_throwsConflict() {
            // Arrange
            UUID parentId = UUID.randomUUID();
            UUID folderId = UUID.randomUUID();
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(organizationId,
                    parentId, "Archive", folderId)).thenReturn(true);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureNameFree(organizationId, parentId, "Archive", folderId))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Nested
    @DisplayName("Ensure a failed save was not a name race")
    class EnsureNameFreeOnSave {

        @Test
        @DisplayName("A violation of the sibling name index answers DOC_STA_003")
        void nameIndexViolation_throwsConflict() {
            // Arrange
            DataIntegrityViolationException exception = new DataIntegrityViolationException("duplicate",
                    new ConstraintViolationException("duplicate key", new SQLException("duplicate"),
                            DocumentFolderConstant.NAME_UNIQUE_INDEX));

            // Act and assert
            assertThatThrownBy(() -> validator.ensureNameFreeOnSave(exception, organizationId, UUID.randomUUID()))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException conflict) ->
                            assertThat(conflict.getErrorCode()).isEqualTo("DOC_STA_003"));
        }

        @Test
        @DisplayName("The index name is compared with case ignored")
        void nameIndexViolationInOtherCase_throwsConflict() {
            // Arrange
            DataIntegrityViolationException exception = new DataIntegrityViolationException("duplicate",
                    new ConstraintViolationException("duplicate key", new SQLException("duplicate"),
                            DocumentFolderConstant.NAME_UNIQUE_INDEX.toUpperCase()));

            // Act and assert
            assertThatThrownBy(() -> validator.ensureNameFreeOnSave(exception, organizationId, null))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("A violation of another constraint is left to the caller")
        void otherConstraintViolation_doesNotThrow() {
            // Arrange
            DataIntegrityViolationException exception = new DataIntegrityViolationException("fk",
                    new ConstraintViolationException("fk", new SQLException("fk"), "document_folders_parent_fk"));

            // Act and assert
            assertThatCode(() -> validator.ensureNameFreeOnSave(exception, organizationId, null))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A failure without a constraint violation is left to the caller")
        void failureWithoutConstraint_doesNotThrow() {
            // Arrange
            DataIntegrityViolationException exception = new DataIntegrityViolationException("other");

            // Act and assert
            assertThatCode(() -> validator.ensureNameFreeOnSave(exception, organizationId, null))
                    .doesNotThrowAnyException();
            verifyNoInteractions(documentFolderRepository);
        }
    }
}
