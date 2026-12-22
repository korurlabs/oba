package com.korur.oba.apps.otak.relation.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.contact.constant.ContactConstant;
import com.korur.oba.apps.otak.contact.entity.Contact;
import com.korur.oba.apps.otak.relation.constant.RelationConstant;
import com.korur.oba.apps.otak.relation.dto.request.RelationQueryRequest;
import com.korur.oba.apps.otak.relation.entity.Relation;
import com.korur.oba.apps.otak.relation.enums.PipelineStage;
import com.korur.oba.apps.otak.relation.enums.RelationType;
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * JPA Specification builder for Relation entity queries.
 * <p>
 * The optional filters return noOp() with cb.conjunction() for a null parameter, so
 * they chain correctly with AND. The organization filter has no no-op.
 */
public final class RelationSpecification {

    private RelationSpecification() {
        throw new UnsupportedOperationException(CommonConstant.UTILITY_CLASS_MESSAGE);
    }

    /**
     * Returns a no-op specification that matches all records.
     */
    private static Specification<Relation> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Filters relations owned by the given organization. Unlike the optional filters it has
     * no no-op for null: the organization separates tenants, so a missing id must match
     * nothing rather than every organization's relations.
     */
    public static Specification<Relation> belongsToOrganization(UUID organizationId) {
        return (root, query, cb) -> cb.equal(root.get(RelationConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    /**
     * Filters relations of the given types. Returns no-op if {@code types} is null or empty,
     * so that the list holds every type.
     */
    private static Specification<Relation> hasTypes(List<RelationType> types) {
        if (types == null || types.isEmpty()) {
            return noOp();
        }
        return (root, query, cb) -> root.get(RelationConstant.FIELD_TYPE).in(types);
    }

    /**
     * Filters relations by stage, whatever the type filter: a stage belongs to one type, so
     * naming it is enough, and a stage of a type the type filter leaves out matches nothing.
     * A supplier has no stage, so it never matches a stage filter. Without stages every
     * relation matches, unless {@code hideInactiveLeads} asks to leave out the leads at
     * {@link PipelineStage#INACTIVE_LEAD_STAGES}: a pipeline view hides LOST and PARKED leads,
     * while a picker or an event's relations must still reach them. Named stages ignore the flag.
     */
    private static Specification<Relation> byStages(List<PipelineStage> stages, boolean hideInactiveLeads) {
        if (stages != null && !stages.isEmpty()) {
            return (root, query, cb) -> root.get(RelationConstant.FIELD_STAGE).in(stages);
        }
        if (!hideInactiveLeads) {
            return noOp();
        }
        return (root, query, cb) -> cb.not(cb.and(
                cb.equal(root.get(RelationConstant.FIELD_TYPE), RelationType.LEAD),
                root.get(RelationConstant.FIELD_STAGE).in(PipelineStage.INACTIVE_LEAD_STAGES)));
    }

    /**
     * Filters relations of one owner. Returns no-op if {@code ownerUserId} is null.
     */
    private static Specification<Relation> byOwner(UUID ownerUserId) {
        if (ownerUserId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(RelationConstant.FIELD_OWNER_USER_ID), ownerUserId);
    }

    /**
     * Case-insensitive search on the relation name. The wildcards of LIKE are escaped, so a
     * search for "100%" matches only that text. Returns no-op if {@code keyword} is null or blank.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private static Specification<Relation> searchSpecification(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(RelationConstant.LIKE_SPECIAL_CHARACTERS_PATTERN, RelationConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = RelationConstant.LIKE_WILDCARD + escaped + RelationConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.like(
                cb.lower(root.get(RelationConstant.FIELD_NAME)), pattern, RelationConstant.LIKE_ESCAPE);
    }

    /**
     * Builds the specification of the mention search: the relations of one organization whose
     * name holds the search text. The organization scope is always applied, so a search never
     * reaches another tenant's relations, and the text is matched literally, wildcards included.
     * A null or blank search matches every relation of the organization.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     *
     * @param organizationId the organization whose relations are searched
     * @param search         the text the relation name must hold, or null for none
     * @return combined specification of the organization scope and the name search
     */
    public static Specification<Relation> searchByName(UUID organizationId, String search) {
        return belongsToOrganization(organizationId).and(searchSpecification(search));
    }

    /**
     * Filters relations by whether they have a contact, so that a caller can find the
     * relations that still need a person to talk to. Returns no-op if {@code hasContacts}
     * is null. A contact always carries its relation's organization, so the relation id
     * alone ties the subquery to the relation.
     */
    private static Specification<Relation> byContacts(Boolean hasContacts) {
        if (hasContacts == null) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> contact = query.subquery(UUID.class);
            Root<Contact> contactRoot = contact.from(Contact.class);
            contact.select(contactRoot.get(ContactConstant.FIELD_ID)).where(
                    cb.equal(contactRoot.get(ContactConstant.FIELD_RELATION_ID), root.get(RelationConstant.FIELD_ID)));
            return hasContacts ? cb.exists(contact) : cb.not(cb.exists(contact));
        };
    }

    /**
     * Filters relations linked to one event. Returns no-op if {@code eventId} is null.
     */
    private static Specification<Relation> byEvent(UUID eventId) {
        if (eventId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(RelationConstant.FIELD_EVENT_ID), eventId);
    }

    /**
     * Filters relations linked to one campaign. Returns no-op if {@code campaignId} is null.
     */
    private static Specification<Relation> byCampaign(UUID campaignId) {
        if (campaignId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(RelationConstant.FIELD_CAMPAIGN_ID), campaignId);
    }

    /**
     * Builds the specification of the relations list: one organization, and the optional
     * type, stage, owner, name, contact, event and campaign filters. Without a type every type
     * matches; without a stage every relation matches, but the inactive leads when the request
     * asks to hide them.
     *
     * @param organizationId the organization whose relations are listed
     * @param request        the list filters
     * @return combined specification with all applicable filters
     */
    public static Specification<Relation> filterBy(UUID organizationId, RelationQueryRequest request) {
        return belongsToOrganization(organizationId)
                .and(hasTypes(request.getType()))
                .and(byStages(request.getStage(), request.isHideInactiveLeads()))
                .and(byOwner(request.getOwnerUserId()))
                .and(searchSpecification(request.getSearch()))
                .and(byContacts(request.getHasContacts()))
                .and(byEvent(request.getEventId()))
                .and(byCampaign(request.getCampaignId()));
    }
}
