package com.korur.oba.shrine.document.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.document.constant.helper.DocumentMentionProviderLogConstant;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.service.document.DocumentQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.provider.MentionProvider;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Finds the documents of one organization as mention targets, labelled with the document title and
 * linked to the document page under Otak.
 *
 * Bigger picture:
 * A document title can reveal what an organization agrees with its relations, so this provider checks
 * access itself, with the rule the document endpoints apply to the library: the app and the read role
 * of a relation's documents, taken from {@link DocumentEntityType#RELATION}. Only an active member whose
 * role reaches that read role and who may open that app gets search or resolve results or counts as a
 * reader, and anyone else costs no document query. A guest never sees a document title through a
 * mention. Because the rule is read from the access type and not written here again, a raised read
 * role reaches mentions too. Every document read is scoped to the organization, and an unknown or
 * deleted document is left out, never thrown for.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class DocumentMentionProvider implements MentionProvider {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentMentionProvider.class);

    // Documents are read with the rights of a relation's documents, as the library endpoints read them.
    private static final ResourceAccessType DOCUMENT_ACCESS = DocumentEntityType.RELATION.getResourceAccessType();

    // The app a document reader must be able to open.
    private static final App DOCUMENT_APP = DOCUMENT_ACCESS.getApp();

    // The lowest organization role that may read documents.
    private static final OrganizationMemberRole DOCUMENT_READ_ROLE =
            DOCUMENT_ACCESS.minimumRole(ResourceAccessAction.READ);

    // Every organization role at or above the read role, for reading the readers in one query.
    private static final Set<OrganizationMemberRole> DOCUMENT_READER_ROLES = buildReaderRoles(DOCUMENT_READ_ROLE);

    // The document page inside Otak; the document id follows it.
    private static final String DOCUMENT_PATH_PREFIX = "/documents/";

    private final DocumentQueryService documentQueryService;

    private final AppAccessQueryService appAccessQueryService;

    private final OrganizationMemberQueryService organizationMemberQueryService;

    private final LoggingService loggingService;

    /** {@inheritDoc} */
    @Override
    public MentionEntityType type() {
        return MentionEntityType.DOCUMENT;
    }

    /** {@inheritDoc} Empty for a user who may not read documents; the search text is never logged. */
    @Override
    public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
        // Record what was asked; the search text is left out because it may hold a name.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.TARGETS_SEARCHING,
                amount);
        // A picker without room for a target needs no access check and no document.
        boolean targetsWanted = amount >= 1;
        // Find out whether the user's membership, role and app access open the documents.
        boolean documentReader = isDocumentReader(orgId, user, targetsWanted);
        // Read the matching documents in title order, unless the user may not read them or none is wanted.
        List<Document> readableDocuments = findReadableDocuments(orgId, search, amount, documentReader);
        // Describe every document as a mention target with its title and page.
        List<MentionTargetSummary> documentTargets = buildDocumentTargets(readableDocuments);
        // Record how many targets the picker gets.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.TARGETS_SEARCHED,
                documentTargets.size());
        return documentTargets;
    }

    /** {@inheritDoc} Empty for a user who may not read documents. */
    @Override
    public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
        // Record how many documents were asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.TARGETS_RESOLVING,
                ids.size());
        // A request without ids needs no access check and no document.
        boolean targetsWanted = !ids.isEmpty();
        // Find out whether the user's membership, role and app access open the documents.
        boolean documentReader = isDocumentReader(orgId, user, targetsWanted);
        // Read the asked documents of the organization, unless the user may not read them or none was asked.
        List<Document> requestedDocuments = findRequestedDocuments(orgId, ids, documentReader);
        // Describe every document as a mention target with its title and page.
        List<MentionTargetSummary> documentTargets = buildDocumentTargets(requestedDocuments);
        // Keep only the documents that were asked for; any other id has no target.
        Map<UUID, MentionTargetSummary> requestedTargets = selectRequestedTargets(documentTargets, ids);
        // Record how many of the asked documents resolved.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.TARGETS_RESOLVED,
                ids.size(), requestedTargets.size());
        return requestedTargets;
    }

    /** {@inheritDoc} Readers are active members whose role reaches the read role and who may open the app. */
    @Override
    public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        // Record which document's mention is checked and for how many users.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FILTERING,
                entityId, userIds.size());
        // Find out whether the mentioned document exists in the organization, unless no user is to be checked.
        boolean documentFound = isMentionedDocumentFound(orgId, entityId, userIds);
        // Keep the given users who hold a reader role and may open the app, in the given order.
        Set<UUID> readers = findReaders(orgId, userIds, documentFound);
        // Record how many of the given users may read the mention.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FILTERED,
                entityId, userIds.size(), readers.size());
        return readers;
    }

    /**
     * Collects every organization role at or above the read role, so the readers query asks for exactly
     * the roles the read check lets through and a guest is never among them.
     */
    private static Set<OrganizationMemberRole> buildReaderRoles(OrganizationMemberRole readRole) {
        Set<OrganizationMemberRole> readerRoles = EnumSet.noneOf(OrganizationMemberRole.class);
        // Keep each role that grants at least the read role.
        for (OrganizationMemberRole role : OrganizationMemberRole.values()) {
            if (role.isAtLeast(readRole)) {
                readerRoles.add(role);
            }
        }
        return Set.copyOf(readerRoles);
    }

    /**
     * True for an active member whose role reaches the read role and who may open the app. Nothing is
     * read when no target is wanted. The access check takes ids, because this provider runs outside a
     * transaction and the membership's organization is lazy.
     */
    private boolean isDocumentReader(UUID orgId, User user, boolean targetsWanted) {
        UUID userId = null;
        // A call for no user has no id to check.
        if (user != null) {
            userId = user.getId();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READER_CHECKING,
                userId, targetsWanted);
        OrganizationMember membership = null;
        // Only a known user who wants a target costs a membership query.
        if (targetsWanted && userId != null) {
            membership = organizationMemberQueryService.findMember(orgId, userId).orElse(null);
        }
        boolean documentReader = false;
        // Only an active membership whose role reaches the read role may open the documents of the app.
        if (membership != null
                && membership.getStatus() == OrganizationMemberStatus.ACTIVE
                && membership.getRole().isAtLeast(DOCUMENT_READ_ROLE)) {
            documentReader = appAccessQueryService.hasAppAccess(orgId, userId, DOCUMENT_APP);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READER_CHECKED,
                userId, documentReader);
        return documentReader;
    }

    /** Reads the first amount matching documents in title order; a non-reader or amount below 1 reads nothing. */
    private List<Document> findReadableDocuments(UUID orgId, String search, int amount, boolean documentReader) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENTS_FINDING,
                amount);
        List<Document> readableDocuments = List.of();
        // Only a reader who wants at least one target costs a query.
        if (documentReader && amount >= 1) {
            readableDocuments = documentQueryService.search(orgId, search, amount);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENTS_FOUND,
                readableDocuments.size());
        return readableDocuments;
    }

    /** Reads the asked documents of the organization; a non-reader or an empty request reads nothing. */
    private List<Document> findRequestedDocuments(UUID orgId, Collection<UUID> ids, boolean documentReader) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENTS_FINDING,
                ids.size());
        List<Document> requestedDocuments = List.of();
        // Only a reader who asks for at least one document costs a query.
        if (documentReader && !ids.isEmpty()) {
            requestedDocuments = documentQueryService.getEntities(orgId, ids);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENTS_FOUND,
                requestedDocuments.size());
        return requestedDocuments;
    }

    /** True when the mentioned document exists in the organization; without users to check nothing is read. */
    private boolean isMentionedDocumentFound(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DocumentMentionProviderLogConstant.MENTIONED_DOCUMENT_FINDING, entityId, userIds.size());
        boolean documentFound = false;
        // Only a mention with users to check costs a query.
        if (!userIds.isEmpty()) {
            documentFound = !documentQueryService.getEntities(orgId, List.of(entityId)).isEmpty();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DocumentMentionProviderLogConstant.MENTIONED_DOCUMENT_FOUND, entityId, documentFound);
        return documentFound;
    }

    /**
     * Picks the given users who are active with a reader role and may open the app, in the given order.
     * A mention of a document that was not found has no readers and costs no member or access query.
     */
    private Set<UUID> findReaders(UUID orgId, Collection<UUID> userIds, boolean documentFound) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FINDING,
                userIds.size(), documentFound);
        Set<UUID> readers = new LinkedHashSet<>();
        // A mention of a document that is gone has no readers to look up.
        if (!documentFound) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FOUND,
                    readers.size());
            return readers;
        }
        Set<UUID> appUsers = appAccessQueryService.findUserIdsWithAppAccess(orgId, DOCUMENT_APP, userIds);
        Set<UUID> readerRoleUsers =
                organizationMemberQueryService.findActiveUserIdsByRoles(orgId, DOCUMENT_READER_ROLES);
        // Keep each given user found among both the app users and the reader roles, in the given order.
        for (UUID userId : userIds) {
            if (appUsers.contains(userId) && readerRoleUsers.contains(userId)) {
                readers.add(userId);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FOUND,
                readers.size());
        return readers;
    }

    /** Describes each document as a mention target in the order read: its title, and the document page. */
    private List<MentionTargetSummary> buildDocumentTargets(List<Document> documents) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DocumentMentionProviderLogConstant.DOCUMENT_TARGETS_BUILDING, documents.size());
        List<MentionTargetSummary> documentTargets = new ArrayList<>();
        // Describe every document, keeping the order of the query.
        for (Document document : documents) {
            String path = DOCUMENT_PATH_PREFIX + document.getId();
            documentTargets.add(new MentionTargetSummary(MentionEntityType.DOCUMENT, document.getId(),
                    document.getTitle(), path));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENT_TARGETS_BUILT,
                documentTargets.size());
        return documentTargets;
    }

    /** Picks the targets whose document was asked for, by document id; an asked id without a target stays out. */
    private Map<UUID, MentionTargetSummary> selectRequestedTargets(List<MentionTargetSummary> documentTargets,
                                                                   Collection<UUID> ids) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DocumentMentionProviderLogConstant.REQUESTED_TARGETS_SELECTING, documentTargets.size(), ids.size());
        Set<UUID> requestedDocuments = new HashSet<>(ids);
        Map<UUID, MentionTargetSummary> requestedTargets = new HashMap<>();
        // Keep every document target that was asked for, by its document id.
        for (MentionTargetSummary target : documentTargets) {
            if (requestedDocuments.contains(target.id())) {
                requestedTargets.put(target.id(), target);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DocumentMentionProviderLogConstant.REQUESTED_TARGETS_SELECTED, requestedTargets.size());
        return requestedTargets;
    }
}
