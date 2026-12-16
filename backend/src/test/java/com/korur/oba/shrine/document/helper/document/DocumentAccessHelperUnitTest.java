package com.korur.oba.shrine.document.helper.document;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.access.service.ResourceAccessQueryService;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

/**
 * Purpose:
 * Proves the access rule per kind of document: an HTML document asks its owner, a FILE document the
 * organization's role and Otak access.
 *
 * Bigger picture:
 * Every read and write of one document goes through this check, so a FILE document without an
 * owner must never reach the owner check.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
class DocumentAccessHelperUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private ResourceAccessQueryService resourceAccessQueryService;

    @Mock
    private OrganizationAccessService organizationAccessService;

    @Mock
    private LoggingService loggingService;

    private DocumentAccessHelper helper;
    private User user;

    /**
     * Purpose:
     * Builds the helper on its mocks and a caller with an id.
     *
     * Bigger picture:
     * Every test starts from a fresh helper and caller.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @BeforeEach
    void setUp() {
        helper = new DocumentAccessHelper(resourceAccessQueryService, organizationAccessService, loggingService);
        user = User.builder().build();
        user.setId(UUID.randomUUID());
    }

    /**
     * Purpose:
     * Builds a FILE document of the organization without an owner.
     *
     * Bigger picture:
     * The shape an imported file has.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @return the document
     */
    private Document fileDocument() {
        return Document.builder().id(UUID.randomUUID()).organizationId(organizationId).kind(DocumentKind.FILE)
                .build();
    }

    /**
     * Purpose:
     * Groups the tests of verifying access to one document.
     *
     * Bigger picture:
     * The kind decides which rule applies.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Nested
    @DisplayName("Verifying access to a document")
    class VerifyAccess {

        /**
         * Purpose:
         * Proves that reading a FILE document asks the organization for the Otak read role.
         *
         * Bigger picture:
         * A FILE document has no owner to ask.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("Reading a FILE document needs the read role and Otak access in the organization")
        void fileDocumentRead_checksTheOrganizationRoleAndOtak() {
            // Arrange
            Document document = fileDocument();

            // Act
            helper.verifyAccess(user, organizationId, document, ResourceAccessAction.READ);

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    ResourceAccessType.RELATION.minimumRole(ResourceAccessAction.READ), App.OTAK);
            verifyNoInteractions(resourceAccessQueryService);
        }

        /**
         * Purpose:
         * Proves that deleting a FILE document asks for the write role of a relation.
         *
         * Bigger picture:
         * Library files are deleted with the rights of a relation's documents.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("Deleting a FILE document needs the write role of a relation's documents")
        void fileDocumentDelete_checksTheWriteRole() {
            // Arrange
            Document document = fileDocument();

            // Act
            helper.verifyAccess(user, organizationId, document, ResourceAccessAction.DELETE);

            // Assert
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    OrganizationMemberRole.MEMBER, App.OTAK);
        }

        /**
         * Purpose:
         * Proves that a refusal of the organization check reaches the caller.
         *
         * Bigger picture:
         * A member without Otak access must not read a library file.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("A caller without Otak access is refused a FILE document")
        void fileDocumentWithoutOtakAccess_throwsForbidden() {
            // Arrange
            Document document = fileDocument();
            doThrow(new ForbiddenException()).when(organizationAccessService).verifyOrganizationAccess(organizationId,
                    user.getId(), OrganizationMemberRole.MEMBER, App.OTAK);

            // Act and assert
            assertThatThrownBy(() -> helper.verifyAccess(user, organizationId, document, ResourceAccessAction.READ))
                    .isInstanceOf(ForbiddenException.class);
        }

        /**
         * Purpose:
         * Proves that an HTML document still asks its owner.
         *
         * Bigger picture:
         * The owner rule of HTML documents is unchanged by the FILE kind.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         */
        @Test
        @DisplayName("An HTML document is checked against its owning relation")
        void htmlDocument_checksItsOwner() {
            // Arrange
            UUID relationId = UUID.randomUUID();
            Document document = Document.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .entityType(DocumentEntityType.RELATION).entityId(relationId).build();

            // Act
            helper.verifyAccess(user, organizationId, document, ResourceAccessAction.WRITE);

            // Assert
            verify(resourceAccessQueryService).verifyResourceAccess(user, organizationId, ResourceAccessType.RELATION,
                    relationId, ResourceAccessAction.WRITE);
            verifyNoInteractions(organizationAccessService);
        }
    }
}
