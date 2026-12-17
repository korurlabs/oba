package com.korur.oba.shrine.document.mapper.document;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.otak.relation.service.RelationQueryService;
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.dto.response.document.DocumentDetailResponse;
import com.korur.oba.shrine.document.dto.response.document.DocumentListResponse;
import com.korur.oba.shrine.document.dto.response.document.embedded.DocumentSnapshotEmbeddedResponse;
import com.korur.oba.shrine.document.dto.response.document.embedded.DocumentUserEmbeddedResponse;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.helper.common.DocumentFileStorage;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.legalentity.dto.response.LegalEntityListResponse;
import com.korur.oba.shrine.legalentity.service.LegalEntityQueryService;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentResponse;
import com.korur.oba.shrine.storage.service.attachment.AttachmentQueryService;

/**
 * Builds the document responses with the values other domains own: the relation name
 * ({@link RelationQueryService}), the legal entity short name ({@link LegalEntityQueryService}),
 * the last editor's display name ({@link UserQueryService}) and the snapshots
 * ({@link AttachmentQueryService}). Every value is read in one batch per page, never once per
 * row, and through the owning domain's query service, never its repository.
 *
 * Callers: {@link com.korur.oba.shrine.document.service.document.impl.DocumentQueryServiceImpl}
 * for reads and {@link com.korur.oba.shrine.document.service.document.impl.DocumentServiceImpl}
 * for the response of every write. The caller has checked access to the owners first.
 */
@Component
@RequiredArgsConstructor
public class DocumentMapperHelper {

    private final DocumentMapper documentMapper;
    private final RelationQueryService relationQueryService;
    private final LegalEntityQueryService legalEntityQueryService;
    private final UserQueryService userQueryService;
    private final AttachmentQueryService attachmentQueryService;
    private final DocumentFileStorage documentFileStorage;

    /**
     * Maps a page of documents to list items with five reads in all: relation names, legal
     * entities, editors and snapshot counts, each once for the whole page.
     *
     * @param organizationId the organization of the request
     * @param documents      the documents of the page
     * @return the list items, in the order of the documents
     */
    public List<DocumentListResponse> toListResponses(UUID organizationId, List<Document> documents) {
        if (documents.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> relationNames = relationNames(organizationId, documents);
        Map<UUID, String> shortNames = legalEntityShortNames(organizationId);
        Map<UUID, String> editors = displayNames(documents.stream().map(Document::getUpdatedById)
                .collect(Collectors.toSet()));
        Map<UUID, Long> snapshotCounts = attachmentQueryService.countAttachmentsByDocuments(organizationId,
                documents.stream().map(Document::getId).toList());
        return documents.stream()
                .map(document -> documentMapper.toListResponse(document,
                        findRelationName(relationNames, document),
                        shortNames.get(document.getLegalEntityId()),
                        snapshotCounts.getOrDefault(document.getId(), 0L),
                        new DocumentUserEmbeddedResponse(document.getUpdatedById(),
                                editors.get(document.getUpdatedById()))))
                .toList();
    }

    /**
     * Maps one document to its detail, with its snapshots and the outreach title of each.
     *
     * @param organizationId the organization of the request
     * @param document       the document
     * @return the detail
     */
    public DocumentDetailResponse toDetailResponse(UUID organizationId, Document document) {
        String relationName = findRelationName(relationNames(organizationId, List.of(document)), document);
        // A FILE document is issued by no legal entity
        String shortName = findLegalEntityShortName(organizationId, document.getLegalEntityId());
        String editor = displayNames(Set.of(document.getUpdatedById())).get(document.getUpdatedById());
        // The stored file downloads under its original name, not the blob's UUID name
        String fileUrl = signFileUrl(document);
        return documentMapper.toDetailResponse(document, relationName, shortName,
                new DocumentUserEmbeddedResponse(document.getUpdatedById(), editor),
                snapshots(organizationId, document), fileUrl);
    }

    /**
     * Purpose:
     * Picks the name of the relation that owns a document from the names read for its page.
     *
     * Bigger picture:
     * A FILE document, or one owned by another entity type, has no relation and shows no name. The
     * names map can be immutable and refuse a null key, so the lookup runs only with a relation id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param relationNames the name per relation id
     * @param document      the document
     * @return the relation name, or null without an owning relation
     */
    private String findRelationName(Map<UUID, String> relationNames, Document document) {
        UUID relationId = documentMapper.relationIdOf(document);
        if (relationId == null) {
            return null;
        }
        return relationNames.get(relationId);
    }

    /**
     * Purpose:
     * Reads the short name of the legal entity that issues a document.
     *
     * Bigger picture:
     * Only an HTML document names a legal entity; a FILE document has none and shows no name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param organizationId the organization of the request
     * @param legalEntityId  the legal entity, or null
     * @return the short name, or null without a legal entity
     */
    private String findLegalEntityShortName(UUID organizationId, UUID legalEntityId) {
        if (legalEntityId == null) {
            return null;
        }
        return legalEntityQueryService.getEntity(organizationId, legalEntityId).getShortName();
    }

    /**
     * Purpose:
     * Signs the download URL of the stored file of a FILE document.
     *
     * Bigger picture:
     * An HTML document has no stored file and answers null; its HTML and PDF are signed by the mapper.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param document the document
     * @return the signed URL, or null without a stored file
     */
    private String signFileUrl(Document document) {
        if (document.getFileBlobUrl() == null) {
            return null;
        }
        return documentFileStorage.signDownloadUrl(document.getFileBlobUrl(), document.getFileName());
    }

    /**
     * Reads the names of the owning relations of the documents in one query.
     *
     * @param organizationId the organization of the request
     * @param documents      the documents
     * @return the name per relation id
     */
    public Map<UUID, String> relationNames(UUID organizationId, Collection<Document> documents) {
        Set<UUID> relationIds = documents.stream()
                .map(documentMapper::relationIdOf)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        return relationQueryService.getNames(organizationId, relationIds);
    }

    /**
     * Reads the outreach title of every mail of the document's relation, the mails its
     * snapshots can sit on, in one query.
     *
     * @param organizationId the organization of the request
     * @param document       the document
     * @return the outreach title per mail id; empty for a document not owned by a relation
     */
    public Map<UUID, String> outreachTitles(UUID organizationId, Document document) {
        UUID relationId = documentMapper.relationIdOf(document);
        return relationId == null ? Map.of() : relationQueryService.getMailOutreachTitles(organizationId, relationId);
    }

    /**
     * The snapshots of a document, newest first, each with the outreach title of its mail.
     */
    private List<DocumentSnapshotEmbeddedResponse> snapshots(UUID organizationId, Document document) {
        List<AttachmentResponse> attachments = attachmentQueryService.listAttachmentsByDocument(organizationId,
                document.getId());
        if (attachments.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> titles = outreachTitles(organizationId, document);
        return attachments.stream()
                .map(attachment -> new DocumentSnapshotEmbeddedResponse(attachment.id(), attachment.entityId(),
                        titles.get(attachment.entityId()), attachment.createdAt()))
                .toList();
    }

    /**
     * The short name of every legal entity of the organization, one read; an organization
     * has a handful of legal entities, so the whole list is cheaper than a lookup per id.
     */
    private Map<UUID, String> legalEntityShortNames(UUID organizationId) {
        return legalEntityQueryService.list(organizationId).stream()
                .collect(Collectors.toMap(LegalEntityListResponse::id, LegalEntityListResponse::shortName));
    }

    /**
     * The display name of each given user found: first and last name, or the email when the
     * profile has no name. A user that no longer exists is absent.
     */
    private Map<UUID, String> displayNames(Set<UUID> userIds) {
        Map<UUID, String> names = new HashMap<>();
        for (User user : userQueryService.getUserEntitiesByIds(List.copyOf(userIds))) {
            names.put(user.getId(), displayNameOf(user));
        }
        return names;
    }

    private static String displayNameOf(User user) {
        UserProfile profile = user.getProfile();
        String firstName = profile == null || profile.getFirstName() == null ? "" : profile.getFirstName().trim();
        String lastName = profile == null || profile.getLastName() == null ? "" : profile.getLastName().trim();
        String name = (firstName + DocumentConstant.NAME_SEPARATOR + lastName).trim();
        return name.isEmpty() ? user.getEmail() : name;
    }
}
