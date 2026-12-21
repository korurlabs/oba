package com.korur.oba.apps.otak.relation.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.relation.dto.request.RelationQueryRequest;
import com.korur.oba.apps.otak.relation.dto.response.RelationDetailResponse;
import com.korur.oba.apps.otak.relation.dto.response.RelationListResponse;
import com.korur.oba.apps.otak.relation.dto.response.RelationOwnerCandidateResponse;
import com.korur.oba.apps.otak.relation.entity.Relation;

/**
 * Read service interface for an organization's relations.
 */
public interface RelationQueryService {

    /**
     * Lists one page of the organization's relations of one type, last change first.
     *
     * @param organizationId the organization that owns the relations
     * @param request        the paging and filters
     * @return the page of relations
     */
    Page<RelationListResponse> list(UUID organizationId, RelationQueryRequest request);

    /**
     * Lists the members of the organization that the relation owner picker offers: an ACTIVE
     * membership held by an ACTIVE account, of any role, ordered by first name, last name and
     * email. Each says whether it may open Otak in the organization, read for all members with
     * one query; a create or update that names one without Otak as owner is refused.
     *
     * @param organizationId the organization of the request
     * @return the candidates; empty when the organization has no active member
     */
    List<RelationOwnerCandidateResponse> listOwnerCandidates(UUID organizationId);

    /**
     * Reads one relation of the organization.
     *
     * @param organizationId the organization that owns the relation
     * @param relationId     the relation identifier
     * @return the relation
     */
    RelationDetailResponse get(UUID organizationId, UUID relationId);

    /**
     * Reads one relation entity of the organization, for the services of its contacts.
     * A relation of another organization is not found.
     *
     * @param organizationId the organization that owns the relation
     * @param relationId     the relation identifier
     * @return the relation entity
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException OTK_NOT_001
     *         when the organization has no relation with the id
     */
    Relation getEntity(UUID organizationId, UUID relationId);

    /**
     * Reads one relation entity by id alone, in any organization, for the access check of an attachment whose
     * parent is a relation. The caller must compare the relation's organization with the request's before it
     * uses the relation.
     *
     * @param relationId the relation identifier
     * @return the relation entity
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException OTK_NOT_001
     *         when no relation has the id
     */
    Relation getEntityById(UUID relationId);

    /**
     * Reads the names of the given relations of the organization in one query, for the
     * relation column of a page of documents. A relation of another organization or a deleted
     * one is absent from the result.
     *
     * Called by {@link com.korur.oba.shrine.document.mapper.document.DocumentMapperHelper#relationNames}.
     *
     * @param organizationId the organization
     * @param relationIds    the relations
     * @return the name per relation found; empty for no ids
     */
    Map<UUID, String> getNames(UUID organizationId, Collection<UUID> relationIds);

    /**
     * Tells whether the relation is a supplier of the organization. An unknown id, a relation of
     * another organization, a lead and a customer all answer false, so the answer reveals nothing
     * outside the tenant.
     *
     * Called by {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator#ensureSupplierIsSupplier},
     * so an asset names only a supplier of its own organization.
     *
     * @param organizationId the organization
     * @param relationId     the relation
     * @return true when the relation is a SUPPLIER of the organization
     */
    boolean isSupplier(UUID organizationId, UUID relationId);

    /**
     * Reads the id and name of every supplier of the organization in one query, by name with case ignored and
     * then by id. A relation of another organization, a lead and a customer are left out.
     *
     * Called by {@link com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService#listSupplierCandidates},
     * so the asset supplier picker offers exactly the relations an asset may name.
     *
     * @param organizationId the organization
     * @return the name per supplier id, in name order; empty when the organization has no supplier
     */
    Map<UUID, String> getSupplierNames(UUID organizationId);

    /**
     * Reads the mails of a relation with the title of the outreach that sends each one, in one
     * query. No access check runs here; the caller has checked READ on the relation.
     *
     * Called by {@link com.korur.oba.apps.otak.relation.service.impl.RelationAttachmentQueryServiceImpl}
     * and {@link com.korur.oba.shrine.document.mapper.document.DocumentMapperHelper#outreachTitles}.
     *
     * @param organizationId the organization
     * @param relationId     the relation
     * @return the outreach title per mail id, null for a mail no outreach names; empty when the relation
     *         has no mails
     */
    Map<UUID, String> getMailOutreachTitles(UUID organizationId, UUID relationId);

    /**
     * Purpose:
     * Finds the first relations of the organization whose name contains the search text, for the
     * mention picker of a comment or message.
     *
     * Bigger picture:
     * Only relations of the given organization are read, of every type (lead, customer and supplier).
     * The text is matched literally, with case ignored: a percent sign or an underscore in it matches
     * only itself. A null or blank text matches every relation of the organization. The result is
     * ordered by name with case ignored and then by id, so the same text gives the same list on every
     * call. An amount below one returns an empty list without a query.
     *
     * Called by the search of {@link com.korur.oba.apps.otak.relation.helper.RelationMentionProvider}, which
     * checks Otak access before it reads relations.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization whose relations are searched
     * @param search         the text the name must contain; null or blank matches every name
     * @param amount         the most relations to return
     * @return at most amount relations, by name with case ignored and then by id; empty when amount is
     *         below one or nothing matches
     */
    List<Relation> searchByName(UUID organizationId, String search, int amount);
}
