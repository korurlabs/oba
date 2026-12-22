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
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.service.ResourceAccessQueryService;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

/**
 * Purpose:
 * Checks the caller's access to one document of the organization, by the rule of its kind.
 *
 * Bigger picture:
 * An HTML document belongs to an owner, so access to it is access to that owner. A FILE document
 * has no owner: it belongs to the organization's library, so the caller needs Aru, the documents
 * app, with its minimum role in the organization, the same check the document list makes without a
 * relation filter. Every document endpoint already needs Aru at the request gate, so an HTML document
 * needs both Aru and its owner. The document itself was looked up within the
 * organization first, so another organization's document already answered 404.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.document.service.document.impl.DocumentServiceImpl
 * @see com.korur.oba.shrine.document.service.document.impl.DocumentQueryServiceImpl
 */
@Component
@RequiredArgsConstructor
public class DocumentAccessHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentAccessHelper.class);

    /** The app that opens the library of documents without an owner: Aru, the documents app. */
    public static final App LIBRARY_APP = App.ARU;

    /** The lowest organization role that reads and files the library. */
    public static final OrganizationMemberRole LIBRARY_ROLE = LIBRARY_APP.getMinimumRole();

    // The rights on a relation, which a relation's documents follow.
    private static final ResourceAccessType RELATION_DOCUMENT_ACCESS =
            DocumentEntityType.RELATION.getResourceAccessType();

    /** The app a reader of a relation's documents must be able to open, beside the library app. */
    public static final App RELATION_DOCUMENT_APP = RELATION_DOCUMENT_ACCESS.getApp();

    /** The lowest organization role that reads a relation's documents. */
    public static final OrganizationMemberRole RELATION_DOCUMENT_READ_ROLE =
            RELATION_DOCUMENT_ACCESS.minimumRole(ResourceAccessAction.READ);

    private final ResourceAccessQueryService resourceAccessQueryService;
    private final OrganizationAccessService organizationAccessService;
    private final AppAccessQueryService appAccessQueryService;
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
     * A FILE document has no owner, so its rule is Aru with its minimum role in the organization
     * (ForbiddenException otherwise), for reading and writing alike: every member who may open the
     * documents app reads and files the library. The one place of this rule: used by an upload, the
     * document list, every folder read and write, and by {@link #verifyAccess}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-21
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @param action         what the caller wants to do with the library
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException when the caller may not open Aru
     */
    public void verifyLibraryAccess(User user, UUID organizationId, ResourceAccessAction action) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, VERIFYING_LIBRARY_ACCESS, organizationId, action);

        // Documents in the library are read and written by every member who may open Aru
        organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(), LIBRARY_ROLE, LIBRARY_APP);

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, LIBRARY_ACCESS_VERIFIED, organizationId, action);
    }

    /**
     * Purpose:
     * Tells whether the caller may read the documents that belong to relations.
     *
     * Bigger picture:
     * A relation document is relation data, so reading one needs the relation's app (Otak) with its read
     * role, the same rule {@link #verifyAccess} applies to one such document. The document list and the
     * document mentions ask this to leave relation documents out for a member who opens Aru but not Otak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @return true when the caller may read relation documents
     */
    public boolean isRelationDocumentReader(User user, UUID organizationId) {
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, CHECKING_RELATION_DOCUMENT_READER, organizationId);

        // Relations have no per-user visibility, so the app of a relation with its read role is the whole rule
        boolean relationDocumentReader = appAccessQueryService.hasAppAccess(organizationId, user.getId(),
                RELATION_DOCUMENT_APP);

        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, RELATION_DOCUMENT_READER_CHECKED, organizationId,
                relationDocumentReader);
        return relationDocumentReader;
    }

    /**
     * Purpose:
     * Runs the access check that the kind of the document calls for.
     *
     * Bigger picture:
     * Documents in the library are read and written by every member who may open Aru, so a FILE
     * document asks for Aru in the organization; an HTML document asks for the rights on its owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-21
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
