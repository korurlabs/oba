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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import org.hibernate.exception.ConstraintViolationException;

import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.folder.DocumentFolderConstant;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;
import com.korur.oba.shrine.document.repository.folder.DocumentFolderRepository;

/**
 * Purpose:
 * Proves that the folder validator returns a folder of the organization, answers DOC_NOT_003 for
 * a missing folder and for a folder of another organization alike, and answers DOC_STA_003 for a
 * name a sibling holds, whether the check or the unique index finds it, DOC_VAL_006 for a move
 * into the own subtree and DOC_STA_004 for a delete of a folder that is not empty.
 *
 * Bigger picture:
 * The validator holds the single lookup of one folder by id, so this is where tenant isolation
 * of folders is decided.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
@ExtendWith(MockitoExtension.class)
class DocumentFolderValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DocumentFolderRepository documentFolderRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DocumentFolderValidator validator;

    /**
     * Purpose:
     * Groups the tests of ensuring a folder exists in the organization.
     *
     * Bigger picture:
     * Every folder read and write by id goes through this rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Ensure a folder exists in the organization")
    class EnsureFolderExists {

        /**
         * Purpose:
         * Proves that a folder of the organization is returned as the entity the repository found.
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

        /**
         * Purpose:
         * Proves that a folder the organization does not have answers not found with DOC_NOT_003.
         *
         * Bigger picture:
         * The repository finds no folder of another organization, so a guessed id gets the same answer
         * as a missing one and reveals nothing to another tenant.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

    /**
     * Purpose:
     * Groups the tests of ensuring a folder name is free among its siblings.
     *
     * Bigger picture:
     * Every create and rename of a folder goes through this rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Ensure a folder name is free among its siblings")
    class EnsureNameFree {

        /**
         * Purpose:
         * Proves that on create a name no sibling holds passes.
         *
         * Bigger picture:
         * A free name must never block a new folder.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that on create a name a sibling holds answers DOC_STA_003.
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

        /**
         * Purpose:
         * Proves that at the root level the lookup runs with a null parent.
         *
         * Bigger picture:
         * Root folders are siblings too, so their names must be unique as well.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that on rename the folder itself is left out of the lookup.
         *
         * Bigger picture:
         * A user may keep a folder name or change only its case without a conflict.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that on rename a name another sibling holds answers DOC_STA_003.
         *
         * Bigger picture:
         * A rename must not create the ambiguity a create is refused for.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

    /**
     * Purpose:
     * Groups the tests of turning a failed save on the name index into a conflict.
     *
     * Bigger picture:
     * The unique index is the last guard when two requests take one name at the same time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Ensure a failed save was not a name race")
    class EnsureNameFreeOnSave {

        /**
         * Purpose:
         * Proves that a violation of the sibling name index answers DOC_STA_003.
         *
         * Bigger picture:
         * The request that loses a race for a name gets the same answer as the check gives.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that the index name is compared with case ignored.
         *
         * Bigger picture:
         * A driver may report the constraint name in another case than the migration wrote it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a violation of another constraint is left to the caller.
         *
         * Bigger picture:
         * Only a name race may be reported as a taken name.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

        /**
         * Purpose:
         * Proves that a failure without a constraint violation is left to the caller.
         *
         * Bigger picture:
         * A failure that names no constraint can not be a name race.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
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

    private DocumentFolder folderOf(UUID id, UUID parentId, String name) {
        return DocumentFolder.builder().id(id).organizationId(organizationId).parentId(parentId).name(name).build();
    }

    /**
     * Purpose:
     * Groups the tests of ensuring a folder fits under a new parent.
     *
     * Bigger picture:
     * Every move goes through this rule, which keeps the tree free of loops.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Ensure a folder fits under its new parent")
    class EnsureFitsUnder {

        /**
         * Purpose:
         * Proves that a move into the folder itself answers DOC_VAL_006.
         *
         * Bigger picture:
         * A folder that is its own parent no longer reaches the root.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder moved into itself answers DOC_VAL_006 and the name is not checked")
        void intoItself_throwsValidation() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolder folder = folderOf(folderId, null, "Contracts");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureFitsUnder(organizationId, folder, folderId, List.of(folder)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) ->
                            assertThat(refusal.getErrorCode()).isEqualTo("DOC_VAL_006"));
            verifyNoInteractions(documentFolderRepository);
        }

        /**
         * Purpose:
         * Proves that a move into a direct child answers DOC_VAL_006.
         *
         * Bigger picture:
         * The child would become its own ancestor.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder moved into its own child answers DOC_VAL_006")
        void intoChild_throwsValidation() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID childId = UUID.randomUUID();
            DocumentFolder folder = folderOf(folderId, null, "Contracts");
            DocumentFolder child = folderOf(childId, folderId, "2026");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureFitsUnder(organizationId, folder, childId,
                    List.of(folder, child))).isInstanceOf(ValidationException.class);
        }

        /**
         * Purpose:
         * Proves that a move into a deeper descendant answers DOC_VAL_006.
         *
         * Bigger picture:
         * The walk must follow every ancestor, not only the parent.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder moved into a deeper descendant answers DOC_VAL_006, whatever the list order")
        void intoDeeperDescendant_throwsValidation() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID childId = UUID.randomUUID();
            UUID grandchildId = UUID.randomUUID();
            DocumentFolder folder = folderOf(folderId, null, "Contracts");
            DocumentFolder child = folderOf(childId, folderId, "2026");
            DocumentFolder grandchild = folderOf(grandchildId, childId, "Q1");

            // Act and assert
            assertThatThrownBy(() -> validator.ensureFitsUnder(organizationId, folder, grandchildId,
                    List.of(grandchild, child, folder))).isInstanceOf(ValidationException.class);
        }

        /**
         * Purpose:
         * Proves that a move to the root checks the name among the root folders.
         *
         * Bigger picture:
         * Root folders are siblings, so their names must be unique as well.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder moved to the root is checked only for a name clash at the root")
        void toRoot_checksNameAtRoot() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            DocumentFolder folder = folderOf(folderId, UUID.randomUUID(), "Contracts");
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(organizationId,
                    null, "Contracts", folderId)).thenReturn(false);

            // Act
            validator.ensureFitsUnder(organizationId, folder, null, List.of(folder));

            // Assert
            verify(documentFolderRepository).existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(
                    organizationId, null, "Contracts", folderId);
        }

        /**
         * Purpose:
         * Proves that a move into the subtree of a sibling passes.
         *
         * Bigger picture:
         * Only the own subtree is refused, so ordinary moves stay possible.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder moved into a sibling subtree passes when the name is free there")
        void intoSiblingSubtree_passes() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID siblingId = UUID.randomUUID();
            UUID siblingChildId = UUID.randomUUID();
            DocumentFolder folder = folderOf(folderId, null, "Contracts");
            DocumentFolder sibling = folderOf(siblingId, null, "Invoices");
            DocumentFolder siblingChild = folderOf(siblingChildId, siblingId, "2026");
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(organizationId,
                    siblingChildId, "Contracts", folderId)).thenReturn(false);

            // Act and assert
            assertThatCode(() -> validator.ensureFitsUnder(organizationId, folder, siblingChildId,
                    List.of(folder, sibling, siblingChild))).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Proves that a name taken under the new parent answers DOC_STA_003.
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
        @DisplayName("A name that a folder under the new parent holds answers DOC_STA_003")
        void nameTakenUnderNewParent_throwsConflict() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID parentId = UUID.randomUUID();
            DocumentFolder folder = folderOf(folderId, null, "Contracts");
            DocumentFolder parent = folderOf(parentId, null, "Archive");
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(organizationId,
                    parentId, "Contracts", folderId)).thenReturn(true);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureFitsUnder(organizationId, folder, parentId,
                    List.of(folder, parent))).isInstanceOfSatisfying(ConflictException.class,
                    (ConflictException conflict) -> assertThat(conflict.getErrorCode()).isEqualTo("DOC_STA_003"));
        }

        /**
         * Purpose:
         * Proves that a move under the current parent again passes.
         *
         * Bigger picture:
         * A repeated request gets the same answer as the first one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("Moving under the current parent leaves the folder out of the name check and passes")
        void sameParent_passes() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID parentId = UUID.randomUUID();
            DocumentFolder folder = folderOf(folderId, parentId, "Contracts");
            DocumentFolder parent = folderOf(parentId, null, "Archive");
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(organizationId,
                    parentId, "Contracts", folderId)).thenReturn(false);

            // Act and assert
            assertThatCode(() -> validator.ensureFitsUnder(organizationId, folder, parentId,
                    List.of(folder, parent))).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Proves that a loop already in the data does not hang the check.
         *
         * Bigger picture:
         * Bad data must fail a request, never block a thread.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A loop already in the data ends the walk instead of hanging the request")
        void loopInData_doesNotHang() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            UUID firstId = UUID.randomUUID();
            UUID secondId = UUID.randomUUID();
            DocumentFolder folder = folderOf(folderId, null, "Contracts");
            DocumentFolder first = folderOf(firstId, secondId, "A");
            DocumentFolder second = folderOf(secondId, firstId, "B");
            when(documentFolderRepository.existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(organizationId,
                    firstId, "Contracts", folderId)).thenReturn(false);

            // Act and assert
            assertThatCode(() -> validator.ensureFitsUnder(organizationId, folder, firstId,
                    List.of(folder, first, second))).doesNotThrowAnyException();
        }
    }

    /**
     * Purpose:
     * Groups the tests of ensuring a folder is empty before it is deleted.
     *
     * Bigger picture:
     * Every delete goes through this rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Ensure a folder is empty before it is deleted")
    class EnsureFolderEmpty {

        /**
         * Purpose:
         * Proves that a folder holding a document answers DOC_STA_004 without reading subfolders.
         *
         * Bigger picture:
         * One reason to refuse is enough, so no extra query runs.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder that holds a document answers DOC_STA_004 without reading subfolders")
        void holdsDocument_throwsConflict() {
            // Arrange
            UUID folderId = UUID.randomUUID();

            // Act and assert
            assertThatThrownBy(() -> validator.ensureFolderEmpty(organizationId, folderId, true))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException conflict) ->
                            assertThat(conflict.getErrorCode()).isEqualTo("DOC_STA_004"));
            verifyNoInteractions(documentFolderRepository);
        }

        /**
         * Purpose:
         * Proves that a folder holding a subfolder answers DOC_STA_004.
         *
         * Bigger picture:
         * A delete must never lose a subfolder.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder that holds a subfolder answers DOC_STA_004")
        void holdsSubfolder_throwsConflict() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderRepository.existsByOrganizationIdAndParentId(organizationId, folderId))
                    .thenReturn(true);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureFolderEmpty(organizationId, folderId, false))
                    .isInstanceOf(ConflictException.class);
        }

        /**
         * Purpose:
         * Proves that a folder with no document and no subfolder passes.
         *
         * Bigger picture:
         * An empty folder must be deletable.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A folder with no document and no subfolder passes")
        void empty_passes() {
            // Arrange
            UUID folderId = UUID.randomUUID();
            when(documentFolderRepository.existsByOrganizationIdAndParentId(organizationId, folderId))
                    .thenReturn(false);

            // Act and assert
            assertThatCode(() -> validator.ensureFolderEmpty(organizationId, folderId, false))
                    .doesNotThrowAnyException();
        }
    }

    /**
     * Purpose:
     * Groups the tests of turning a delete refused by a foreign key into the not-empty refusal.
     *
     * Bigger picture:
     * Covers the request that loses a race between the emptiness check and the delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    @Nested
    @DisplayName("Turn a delete refused by a foreign key into the not-empty refusal")
    class EnsureFolderEmptyOnDelete {

        /**
         * Purpose:
         * Proves that a subfolder filed in the meantime, stopped by the parent foreign key, answers
         * DOC_STA_004.
         *
         * Bigger picture:
         * The loser of a race gets the same answer as a plain non-empty folder.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A subfolder filed in the meantime, stopped by the parent foreign key, answers DOC_STA_004")
        void parentForeignKey_throwsConflict() {
            // Arrange
            DataIntegrityViolationException exception = new DataIntegrityViolationException("fk",
                    new ConstraintViolationException("fk", new SQLException("fk"),
                            DocumentFolderConstant.PARENT_FOREIGN_KEY));

            // Act and assert
            assertThatThrownBy(() -> validator.ensureFolderEmptyOnDelete(exception, organizationId,
                    UUID.randomUUID())).isInstanceOfSatisfying(ConflictException.class,
                    (ConflictException conflict) -> assertThat(conflict.getErrorCode()).isEqualTo("DOC_STA_004"));
        }

        /**
         * Purpose:
         * Proves that a document filed in the meantime, stopped by the document foreign key, answers
         * DOC_STA_004.
         *
         * Bigger picture:
         * The loser of a race gets the same answer as a plain non-empty folder.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A document filed in the meantime, stopped by the document foreign key, answers DOC_STA_004")
        void documentForeignKey_throwsConflict() {
            // Arrange
            DataIntegrityViolationException exception = new DataIntegrityViolationException("fk",
                    new ConstraintViolationException("fk", new SQLException("fk"),
                            DocumentFolderConstant.DOCUMENT_FOLDER_FOREIGN_KEY.toUpperCase()));

            // Act and assert
            assertThatThrownBy(() -> validator.ensureFolderEmptyOnDelete(exception, organizationId,
                    UUID.randomUUID())).isInstanceOf(ConflictException.class);
        }

        /**
         * Purpose:
         * Proves that another constraint is left to the caller.
         *
         * Bigger picture:
         * Only the folder foreign keys mean a non-empty folder.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("Another constraint is left to the caller")
        void otherConstraint_isIgnored() {
            // Arrange
            DataIntegrityViolationException exception = new DataIntegrityViolationException("other",
                    new ConstraintViolationException("other", new SQLException("other"), "some_other_fk"));

            // Act and assert
            assertThatCode(() -> validator.ensureFolderEmptyOnDelete(exception, organizationId, UUID.randomUUID()))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Proves that a failure without a constraint violation is left to the caller.
         *
         * Bigger picture:
         * An unknown failure must stay visible, never become a 409.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-11
         * @updated 2026-12-11
         */
        @Test
        @DisplayName("A failure without a constraint violation is left to the caller")
        void noConstraint_isIgnored() {
            // Arrange
            DataIntegrityViolationException exception = new DataIntegrityViolationException("plain");

            // Act and assert
            assertThatCode(() -> validator.ensureFolderEmptyOnDelete(exception, organizationId, UUID.randomUUID()))
                    .doesNotThrowAnyException();
        }
    }
}
