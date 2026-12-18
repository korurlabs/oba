package com.korur.oba.shrine.document.helper.document;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import static com.korur.oba.shrine.document.constant.service.document.DocumentServiceLogConstant.*;

import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.access.service.ResourceAccessQueryService;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

/**
 * Purpose:
 * Checks the caller's access to one document of the organization, by the rule of its kind.
 *
 * Bigger picture:
 * An HTML document belongs to an owner, so access to it is access to that owner. A FILE document
 * has no owner: it belongs to the organization's library, so the caller needs the role and app
 * that reading or writing a relation's documents needs in the organization, the same check the
 * document list makes without a relation filter. The document itself was looked up within the
 * organization first, so another organization's document already answered 404.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 * @see com.korur.oba.shrine.document.service.document.impl.DocumentServiceImpl
 * @see com.korur.oba.shrine.document.service.document.impl.DocumentQueryServiceImpl
 */
@Component
@RequiredArgsConstructor
public class DocumentAccessHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentAccessHelper.class);

    private final ResourceAccessQueryService resourceAccessQueryService;
    private final OrganizationAccessService organizationAccessService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Verifies that the caller may take the action on the document.
     *
     * Bigger picture:
     * Called by every read and write of a single document before it reads or changes anything else.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @param document       the document, found within that organization
     * @param action         what the caller wants to do with it
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException when the caller lacks the
     *         role or the app access the action needs
     */
    public void verifyAccess(User user, UUID organizationId, Document document, ResourceAccessAction action) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, VERIFYING_ACCESS, document.getId(), document.getKind(),
                action);

        // A FILE document follows the library's rule, an HTML document the rule of its owner
        verifyByKind(user, organizationId, document, action);

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, ACCESS_VERIFIED, document.getId(), action);
    }

    /**
     * Purpose:
     * Verifies that the caller may take the action on the library of FILE documents.
     *
     * Bigger picture:
     * A FILE document has no owner, so its rule is the role and app of a relation's documents in the
     * organization (ForbiddenException otherwise). Used by an upload and by {@link #verifyAccess}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    public void verifyLibraryAccess(User user, UUID organizationId, ResourceAccessAction action) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, VERIFYING_LIBRARY_ACCESS, organizationId, action);

        // Documents in the library are read and written with the rights of a relation's documents
        ResourceAccessType libraryAccess = DocumentEntityType.RELATION.getResourceAccessType();
        organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(),
                libraryAccess.minimumRole(action), libraryAccess.getApp());

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, LIBRARY_ACCESS_VERIFIED, organizationId, action);
    }

    /**
     * Purpose:
     * Runs the access check that the kind of the document calls for.
     *
     * Bigger picture:
     * Documents in the library are read and written with the rights of a relation's documents, so a
     * FILE document asks for the role and app of a relation in the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param user           the caller
     * @param organizationId the organization of the request
     * @param document       the document
     * @param action         what the caller wants to do with it
     */
    private void verifyByKind(User user, UUID organizationId, Document document, ResourceAccessAction action) {
        if (document.getKind() == DocumentKind.FILE) {
            verifyLibraryAccess(user, organizationId, action);
        } else {
            resourceAccessQueryService.verifyResourceAccess(user, organizationId,
                    document.getEntityType().getResourceAccessType(), document.getEntityId(), action);
        }
    }
}
