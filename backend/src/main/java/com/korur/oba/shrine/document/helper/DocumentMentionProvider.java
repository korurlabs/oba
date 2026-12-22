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
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.document.constant.helper.DocumentMentionProviderLogConstant;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.helper.document.DocumentAccessHelper;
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
 * linked to the document page.
 *
 * Bigger picture:
 * A document title can reveal what an organization agrees with its relations, so this provider checks
 * access itself, with the rule the document endpoints apply, taken from {@link DocumentAccessHelper}:
 * every document needs Aru, the documents app, with its minimum role, and a document with an owner (a
 * relation's document) also needs the relation's app (Otak) with its read role. A member who opens Aru
 * but not Otak finds, resolves and reads only the documents without an owner, as the document list shows
 * them. Anyone who may not open Aru gets nothing and costs no document query, and a guest never sees a
 * document title through a mention. Because the rule is read from the helper and not written here
 * again, a changed library or relation rule reaches mentions too. Every document read is scoped to the
 * organization, and an unknown or deleted document is left out, never thrown for.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DocumentMentionProvider implements MentionProvider {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentMentionProvider.class);

    // Every organization role that reads the library, for reading the readers of a document without an owner in one query.
    private static final Set<OrganizationMemberRole> LIBRARY_READER_ROLES =
            buildReaderRoles(DocumentAccessHelper.LIBRARY_ROLE);

    // Every organization role that reads both the library and a relation's documents, for a document with an owner.
    private static final Set<OrganizationMemberRole> RELATION_DOCUMENT_READER_ROLES =
            buildReaderRoles(DocumentAccessHelper.LIBRARY_ROLE, DocumentAccessHelper.RELATION_DOCUMENT_READ_ROLE);

    // The document page; the document id follows it.
    private static final String DOCUMENT_PATH_PREFIX = "/documents/";

    private final DocumentQueryService documentQueryService;

    private final DocumentAccessHelper documentAccessHelper;

    private final AppAccessQueryService appAccessQueryService;

    private final OrganizationMemberQueryService organizationMemberQueryService;

    private final LoggingService loggingService;

    /**
     * Which documents one user may read: none, only the library of documents without an owner, or every
     * document of the organization.
     */
    private enum DocumentReadScope {
        NONE,
        LIBRARY,
        EVERY_DOCUMENT
    }

    /** {@inheritDoc} */
    @Override
    public MentionEntityType type() {
        return MentionEntityType.DOCUMENT;
    }

    /** {@inheritDoc} Empty for a user who may not open Aru; the search text is never logged. */
    @Override
    public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
        // Record what was asked; the search text is left out because it may hold a name.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.TARGETS_SEARCHING, amount);
        // A picker without room for a target needs no access check and no document.
        boolean targetsWanted = amount >= 1;
        // Find out which documents the user's membership, role and app access open.
        DocumentReadScope readScope = findReadScope(orgId, user, targetsWanted);
        // Read the matching documents the user may read in title order, unless none may be read or none is wanted.
        List<Document> readableDocuments = findReadableDocuments(orgId, search, amount, readScope);
        // Describe every document as a mention target with its title and page.
        List<MentionTargetSummary> documentTargets = buildDocumentTargets(readableDocuments);
        // Record how many targets the picker gets.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.TARGETS_SEARCHED, documentTargets.size());
        return documentTargets;
    }

    /** {@inheritDoc} Empty for a user who may not open Aru; a relation's document needs Otak as well. */
    @Override
    public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
        // Record how many documents were asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.TARGETS_RESOLVING, ids.size());
        // A request without ids needs no access check and no document.
        boolean targetsWanted = !ids.isEmpty();
        // Find out which documents the user's membership, role and app access open.
        DocumentReadScope readScope = findReadScope(orgId, user, targetsWanted);
        // Read the asked documents of the organization that the user may read, unless none may be read or none was asked.
        List<Document> requestedDocuments = findRequestedDocuments(orgId, ids, readScope);
        // Describe every document as a mention target with its title and page.
        List<MentionTargetSummary> documentTargets = buildDocumentTargets(requestedDocuments);
        // Keep only the documents that were asked for; any other id has no target.
        Map<UUID, MentionTargetSummary> requestedTargets = selectRequestedTargets(documentTargets, ids);
        // Record how many of the asked documents resolved.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.TARGETS_RESOLVED,
                ids.size(), requestedTargets.size());
        return requestedTargets;
    }

    /**
     * {@inheritDoc} Readers are active members who may open Aru with its minimum role; for a relation's
     * document they must also reach the relation read role and open Otak.
     */
    @Override
    public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        // Record which document's mention is checked and for how many users.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FILTERING, entityId, userIds.size());
        // Read the mentioned document of the organization, whose owner decides the rule, unless no user is to be checked.
        Document mentionedDocument = findMentionedDocument(orgId, entityId, userIds);
        // Keep the given users who may read that document by the rule of its kind, in the given order.
        Set<UUID> readers = findReaders(orgId, userIds, mentionedDocument);
        // Record how many of the given users may read the mention.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FILTERED,
                entityId, userIds.size(), readers.size());
        return readers;
    }

    /**
     * Collects every organization role that reaches all the given roles, so the readers query asks for
     * exactly the roles the read check lets through and a guest is never among them.
     */
    private static Set<OrganizationMemberRole> buildReaderRoles(OrganizationMemberRole... requiredRoles) {
        Set<OrganizationMemberRole> readerRoles = EnumSet.noneOf(OrganizationMemberRole.class);
        // Keep each role that grants at least every required role.
        for (OrganizationMemberRole role : OrganizationMemberRole.values()) {
            boolean reachesEveryRequiredRole = true;
            for (OrganizationMemberRole requiredRole : requiredRoles) {
                if (!role.isAtLeast(requiredRole)) {
                    reachesEveryRequiredRole = false;
                }
            }
            if (reachesEveryRequiredRole) {
                readerRoles.add(role);
            }
        }
        return Set.copyOf(readerRoles);
    }

    /**
     * Tells which documents the user may read. An active member whose role reaches the library role and
     * who may open Aru reads the library; one who also reaches the relation read role and may open Otak
     * reads every document. Nothing is read when no target is wanted. The access checks take ids, because
     * this provider runs outside a transaction and the membership's organization is lazy.
     */
    private DocumentReadScope findReadScope(UUID orgId, User user, boolean targetsWanted) {
        UUID userId = null;
        // A call for no user has no id to check.
        if (user != null) {
            userId = user.getId();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READER_CHECKING, userId, targetsWanted);
        OrganizationMember membership = null;
        // Only a known user who wants a target costs a membership query.
        if (targetsWanted && userId != null) {
            membership = organizationMemberQueryService.findMember(orgId, userId).orElse(null);
        }
        DocumentReadScope readScope = DocumentReadScope.NONE;
        // Only an active membership whose role reaches the library role may open the library, and only with Aru.
        if (membership != null
                && membership.getStatus() == OrganizationMemberStatus.ACTIVE
                && membership.getRole().isAtLeast(DocumentAccessHelper.LIBRARY_ROLE)
                && appAccessQueryService.hasAppAccess(orgId, userId, DocumentAccessHelper.LIBRARY_APP)) {
            readScope = DocumentReadScope.LIBRARY;
        }
        // A library reader who also reaches the relation read role and opens Otak reads a relation's documents too.
        if (readScope == DocumentReadScope.LIBRARY
                && membership.getRole().isAtLeast(DocumentAccessHelper.RELATION_DOCUMENT_READ_ROLE)
                && documentAccessHelper.isRelationDocumentReader(user, orgId)) {
            readScope = DocumentReadScope.EVERY_DOCUMENT;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READER_CHECKED, userId, readScope);
        return readScope;
    }

    /**
     * Reads the first amount matching documents in title order that the read scope opens. A library reader
     * gets only the documents without an owner, narrowed in the query so the page still holds up to amount
     * documents. Nobody who may read nothing, and no amount below 1, costs a query.
     */
    private List<Document> findReadableDocuments(UUID orgId, String search, int amount, DocumentReadScope readScope) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENTS_FINDING, amount);
        List<Document> readableDocuments = List.of();
        // Only a reader who wants at least one target costs a query; a relation's document needs Otak as well.
        if (readScope == DocumentReadScope.EVERY_DOCUMENT && amount >= 1) {
            readableDocuments = documentQueryService.searchEntities(orgId, search, amount);
        } else if (readScope == DocumentReadScope.LIBRARY && amount >= 1) {
            readableDocuments = documentQueryService.searchLibraryEntities(orgId, search, amount);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENTS_FOUND, readableDocuments.size());
        return readableDocuments;
    }

    /**
     * Reads the asked documents of the organization that the read scope opens. A library reader gets only
     * the documents without an owner. Nobody who may read nothing, and no empty request, costs a query.
     */
    private List<Document> findRequestedDocuments(UUID orgId, Collection<UUID> ids, DocumentReadScope readScope) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENTS_FINDING, ids.size());
        List<Document> requestedDocuments = new ArrayList<>();
        // Only a reader who asks for at least one document costs a query.
        if (readScope != DocumentReadScope.NONE && !ids.isEmpty()) {
            List<Document> askedDocuments = documentQueryService.getEntitiesByIds(orgId, ids);
            // Keep every document the scope opens; a document with an owner is a relation's document.
            for (Document document : askedDocuments) {
                if (readScope == DocumentReadScope.EVERY_DOCUMENT || document.getEntityType() == null) {
                    requestedDocuments.add(document);
                }
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENTS_FOUND, requestedDocuments.size());
        return requestedDocuments;
    }

    /**
     * Reads the mentioned document of the organization, or null when it is unknown, deleted or another
     * organization's. Without users to check nothing is read.
     */
    private Document findMentionedDocument(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DocumentMentionProviderLogConstant.MENTIONED_DOCUMENT_FINDING, entityId, userIds.size());
        Document mentionedDocument = null;
        // Only a mention with users to check costs a query.
        if (!userIds.isEmpty()) {
            List<Document> foundDocuments = documentQueryService.getEntitiesByIds(orgId, List.of(entityId));
            // The organization holds at most one document with this id.
            if (!foundDocuments.isEmpty()) {
                mentionedDocument = foundDocuments.get(0);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DocumentMentionProviderLogConstant.MENTIONED_DOCUMENT_FOUND, entityId, mentionedDocument != null);
        return mentionedDocument;
    }

    /**
     * Picks the given users who may read the mentioned document, in the given order: active with a library
     * role and Aru for every document, and for a relation's document also with the relation read role and
     * Otak. A mention of a document that was not found has no readers and costs no member or access query.
     */
    private Set<UUID> findReaders(UUID orgId, Collection<UUID> userIds, Document mentionedDocument) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FINDING,
                userIds.size(), mentionedDocument != null);
        Set<UUID> readers = new LinkedHashSet<>();
        // A mention of a document that is gone has no readers to look up.
        if (mentionedDocument == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FOUND, readers.size());
            return readers;
        }
        // A document with an owner is a relation's document, which needs Otak beside Aru.
        boolean relationDocument = mentionedDocument.getEntityType() != null;
        Set<UUID> libraryAppUsers =
                appAccessQueryService.findUserIdsWithAppAccess(orgId, DocumentAccessHelper.LIBRARY_APP, userIds);
        Set<UUID> readerRoleUsers;
        Set<UUID> relationAppUsers = Set.of();
        if (relationDocument) {
            relationAppUsers = appAccessQueryService.findUserIdsWithAppAccess(orgId,
                    DocumentAccessHelper.RELATION_DOCUMENT_APP, userIds);
            readerRoleUsers = organizationMemberQueryService.findActiveUserIdsByRoles(orgId, RELATION_DOCUMENT_READER_ROLES);
        } else {
            readerRoleUsers = organizationMemberQueryService.findActiveUserIdsByRoles(orgId, LIBRARY_READER_ROLES);
        }
        // Keep each given user who holds a reader role and every app the document needs, in the given order.
        for (UUID userId : userIds) {
            if (libraryAppUsers.contains(userId)
                    && readerRoleUsers.contains(userId)
                    && (!relationDocument || relationAppUsers.contains(userId))) {
                readers.add(userId);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.READERS_FOUND, readers.size());
        return readers;
    }

    /** Describes each document as a mention target in the order read: its title, and the document page. */
    private List<MentionTargetSummary> buildDocumentTargets(List<Document> documents) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DocumentMentionProviderLogConstant.DOCUMENT_TARGETS_BUILDING, documents.size());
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
