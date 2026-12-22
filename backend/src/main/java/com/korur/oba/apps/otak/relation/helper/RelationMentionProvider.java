package com.korur.oba.apps.otak.relation.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.relation.constant.RelationConstant;
import com.korur.oba.apps.otak.relation.constant.helper.RelationMentionProviderLogConstant;
import com.korur.oba.apps.otak.relation.entity.Relation;
import com.korur.oba.apps.otak.relation.service.RelationQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.provider.MentionProvider;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Finds the relations (leads, customers and suppliers) of one organization as mention targets,
 * labelled with the relation name and linked to the relation page in Otak.
 *
 * Bigger picture:
 * A relation name tells who the organization works with, so this provider checks Otak access itself
 * on top of the check of its caller: only a user who may open Otak (an active owner, admin or member
 * of an active organization with an Otak grant) gets search or resolve results, and anyone else,
 * a guest included, costs no relation query. Every relation read is scoped to the organization, and
 * a deleted, unknown or other organization's relation is left out, never thrown for.
 *
 * The readers of a relation mention are found with two queries, because neither covers every rule
 * alone: {@link AppAccessQueryService#findUserIdsWithAppAccess} does not check the status of the user
 * account, and {@link OrganizationMemberQueryService#findActiveUserIdsByRoles} does not check the
 * status of the organization. Only a user in both results may read the mention.
 *
 * No log line carries the search text or a relation name, only ids and counts.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class RelationMentionProvider implements MentionProvider {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RelationMentionProvider.class);

    private final RelationQueryService relationQueryService;

    private final AppAccessQueryService appAccessQueryService;

    private final OrganizationMemberQueryService organizationMemberQueryService;

    private final LoggingService loggingService;

    /** {@inheritDoc} */
    @Override
    public MentionEntityType type() {
        return MentionEntityType.RELATION;
    }

    /**
     * {@inheritDoc} Empty, without a relation query, for an amount below one or a user without Otak
     * access; at most {@link RelationConstant#MENTION_SEARCH_MAX_AMOUNT} relations are read. The search
     * text is never logged.
     */
    @Override
    public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
        // Record what was asked; the search text is left out because it may hold a name.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.TARGETS_SEARCHING, amount);
        // Find out whether the user may open Otak in the organization; a picker that wants no target is no reader.
        boolean otakReader = isOtakReader(orgId, user, amount);
        // Read the matching relations in name order, unless the user may not read them.
        List<Relation> matchingRelations = findMatchingRelations(orgId, search, amount, otakReader);
        // Describe every relation as a mention target with its name and page.
        List<MentionTargetSummary> relationTargets = buildRelationTargets(matchingRelations);
        // Record how many targets the picker gets.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.TARGETS_SEARCHED, relationTargets.size());
        return relationTargets;
    }

    /**
     * {@inheritDoc} Empty, without a relation query, for no ids or a user without Otak access. An id of
     * another organization or of a deleted or unknown relation is left out.
     */
    @Override
    public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
        // Record how many relations were asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.TARGETS_RESOLVING, ids.size());
        // Find out whether the user may open Otak in the organization; a request for no relation is no reader.
        boolean otakReader = isOtakReader(orgId, user, ids.size());
        // Read the names of the asked relations of the organization, unless the user may not read them.
        Map<UUID, String> requestedNames = findRequestedNames(orgId, ids, otakReader);
        // Describe every asked relation that has a name as a mention target; any other id has no target.
        Map<UUID, MentionTargetSummary> requestedTargets = buildRequestedTargets(ids, requestedNames);
        // Record how many of the asked relations resolved.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.TARGETS_RESOLVED, ids.size(), requestedTargets.size());
        return requestedTargets;
    }

    /**
     * {@inheritDoc} Readers are active owners, admins and members with an active account and Otak access
     * in an active organization, never a guest. Empty, without a member or access query, when the
     * relation is not in the organization, the relation id is null or no user is given.
     */
    @Override
    public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        // Record which relation's mention is checked and for how many users.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.READERS_FILTERING, entityId, userIds.size());
        // Find out whether the mentioned relation still exists in the organization.
        boolean relationFound = isMentionedRelationFound(orgId, entityId, userIds);
        // Keep the given users who hold a reader role and may open Otak, in the given order.
        Set<UUID> readers = findReaders(orgId, userIds, relationFound);
        // Record how many of the given users may read the mention.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.READERS_FILTERED, entityId, userIds.size(), readers.size());
        return readers;
    }

    /**
     * True when the user may open Otak in the organization; a call for no user or wanting no target
     * reads nothing and is false.
     */
    private boolean isOtakReader(UUID orgId, User user, int wantedTargets) {
        UUID userId = null;
        // A call for no user has no id to check.
        if (user != null) {
            userId = user.getId();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.READER_CHECKING, userId, orgId, wantedTargets);
        boolean otakReader = false;
        // Only a known user who wants at least one target costs an access query.
        if (userId != null && wantedTargets > 0) {
            otakReader = appAccessQueryService.hasAppAccess(orgId, userId, App.OTAK);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.READER_CHECKED, userId, otakReader);
        return otakReader;
    }

    /** Reads the first matching relations, capped at the mention search maximum; a non-reader reads nothing. */
    private List<Relation> findMatchingRelations(UUID orgId, String search, int amount, boolean otakReader) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.RELATIONS_FINDING, amount, otakReader);
        List<Relation> matchingRelations = List.of();
        // Only a reader costs a query, and never for more rows than the picker may show.
        if (otakReader) {
            int cappedAmount = Math.min(amount, RelationConstant.MENTION_SEARCH_MAX_AMOUNT);
            matchingRelations = relationQueryService.searchByName(orgId, search, cappedAmount);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.RELATIONS_FOUND, matchingRelations.size());
        return matchingRelations;
    }

    /** Reads the names of the asked relations of the organization; a non-reader reads nothing. */
    private Map<UUID, String> findRequestedNames(UUID orgId, Collection<UUID> ids, boolean otakReader) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.RELATIONS_FINDING, ids.size(), otakReader);
        Map<UUID, String> requestedNames = Map.of();
        // Only a reader costs a query.
        if (otakReader) {
            requestedNames = relationQueryService.getNames(orgId, ids);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.RELATIONS_FOUND, requestedNames.size());
        return requestedNames;
    }

    /** True when the mentioned relation exists in the organization; a null id or no users reads nothing. */
    private boolean isMentionedRelationFound(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.MENTIONED_RELATION_FINDING, entityId, userIds.size());
        boolean relationFound = false;
        // Only a known relation with users to check costs a query.
        if (entityId != null && !userIds.isEmpty()) {
            relationFound = !relationQueryService.getNames(orgId, List.of(entityId)).isEmpty();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.MENTIONED_RELATION_FOUND, entityId, relationFound);
        return relationFound;
    }

    /**
     * Keeps the given users in both reader queries, in the given order (see the class comment for why
     * both). A relation that was not found has no readers and costs no member or access query.
     */
    private Set<UUID> findReaders(UUID orgId, Collection<UUID> userIds, boolean relationFound) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.READERS_FINDING, userIds.size(), relationFound);
        Set<UUID> readers = new LinkedHashSet<>();
        // A mention of a relation that is gone has no readers to look up.
        if (relationFound) {
            readers.addAll(userIds);
            readers.retainAll(organizationMemberQueryService.findActiveUserIdsByRoles(orgId,
                    RelationConstant.MENTION_READER_ROLES));
            readers.retainAll(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.OTAK, userIds));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.READERS_FOUND, readers.size());
        return readers;
    }

    /** Describes each relation as a mention target in the order read: its name as label, its page as path. */
    private List<MentionTargetSummary> buildRelationTargets(List<Relation> relations) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.TARGETS_BUILDING, relations.size());
        List<MentionTargetSummary> relationTargets = new ArrayList<>();
        // Describe every relation, keeping the order of the query.
        for (Relation relation : relations) {
            String path = RelationConstant.MENTION_TARGET_PATH_PREFIX + relation.getId();
            relationTargets.add(new MentionTargetSummary(MentionEntityType.RELATION, relation.getId(),
                    relation.getName(), path));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.TARGETS_BUILT, relationTargets.size());
        return relationTargets;
    }

    /** Describes each asked relation that has a name as a target, by id; an unasked name never becomes one. */
    private Map<UUID, MentionTargetSummary> buildRequestedTargets(Collection<UUID> ids,
                                                                  Map<UUID, String> requestedNames) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.TARGETS_BUILDING, requestedNames.size());
        Map<UUID, MentionTargetSummary> requestedTargets = new HashMap<>();
        // Walk the asked ids, so only a requested relation can get a target.
        for (UUID relationId : ids) {
            String name = requestedNames.get(relationId);
            if (name != null) {
                String path = RelationConstant.MENTION_TARGET_PATH_PREFIX + relationId;
                requestedTargets.put(relationId,
                        new MentionTargetSummary(MentionEntityType.RELATION, relationId, name, path));
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                RelationMentionProviderLogConstant.TARGETS_BUILT, requestedTargets.size());
        return requestedTargets;
    }
}
