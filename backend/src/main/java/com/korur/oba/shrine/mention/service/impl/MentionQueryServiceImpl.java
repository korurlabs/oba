package com.korur.oba.shrine.mention.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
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
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.constant.service.MentionQueryServiceLogConstant;
import com.korur.oba.shrine.mention.dto.internal.MentionRow;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.dto.request.MentionKeyRequest;
import com.korur.oba.shrine.mention.dto.request.MentionResolveRequest;
import com.korur.oba.shrine.mention.dto.request.MentionTargetQueryRequest;
import com.korur.oba.shrine.mention.dto.request.MentionedInQueryRequest;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.dto.response.MentionTargetResponse;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;
import com.korur.oba.shrine.mention.mapper.EntityMentionMapper;
import com.korur.oba.shrine.mention.repository.EntityMentionRepository;
import com.korur.oba.shrine.mention.service.MentionQueryService;
import com.korur.oba.shrine.mention.validator.MentionValidator;

/**
 * Purpose:
 * Reads which objects mention a given object, resolves mentioned items to their label and link, searches for
 * items to mention, and reads the stored mentions of an app's sources; see {@link MentionQueryService}.
 *
 * Bigger picture:
 * Readability is asked of app access and each type's provider, never of another domain's repository.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MentionQueryServiceImpl implements MentionQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MentionQueryServiceImpl.class);

    private final EntityMentionRepository entityMentionRepository;
    private final MentionValidator mentionValidator;
    private final MentionProviderRegistry mentionProviderRegistry;
    private final AppAccessQueryService appAccessQueryService;
    private final EntityMentionMapper entityMentionMapper;
    private final LoggingService loggingService;

    @Override
    public List<MentionSourceResponse> listMentionedIn(UUID organizationId, User user,
                                                       MentionedInQueryRequest request) {
        // Record which object is asked about, by type and id only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MENTIONED_IN_LISTING,
                request.getType(), request.getId());
        // An object the caller may not read answers like a missing one, before any mention is read.
        mentionValidator.ensureTargetReadable(organizationId, user, request.getType(), request.getId());
        // Read the newest mentions in the organization, bounded so one object cannot load unbounded rows.
        List<EntityMention> mentions = entityMentionRepository
                .findByOrganizationIdAndTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(organizationId,
                        request.getType(), request.getId(), Limit.of(MentionConstant.MENTIONED_IN_MAX_ROWS));
        // Gather the mentioning objects per kind, so each kind is asked about once.
        Map<MentionEntityType, Set<UUID>> sourcesByType = groupSourcesByType(mentions);
        // Keep only the mentioning objects the caller may open and read.
        Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableSources =
                resolveReadableByType(organizationId, user, sourcesByType);
        // Show each readable mention in the order it was recorded, newest first.
        List<MentionSourceResponse> sourceRows = buildSourceResponses(mentions, readableSources);
        // Record how many rows were read and how many sources are shown, to explain a short list.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MENTIONED_IN_LISTED,
                request.getType(), request.getId(), mentions.size(), sourceRows.size());
        return sourceRows;
    }

    @Override
    public List<MentionTargetResponse> resolveMentions(UUID organizationId, User user, MentionResolveRequest request) {
        // Record how many items are asked about, repeats included.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MENTIONS_RESOLVING,
                request.items().size());
        // An item mentioned more than once is answered once, at the place it was first asked.
        Set<MentionKeyRequest> askedItems = new LinkedHashSet<>(request.items());
        // Gather the asked items per kind, so each kind is asked about once.
        Map<MentionEntityType, Set<UUID>> askedItemsByType = groupAskedItemsByType(askedItems);
        // Keep only the items the caller may open and read.
        Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableItems =
                resolveReadableByType(organizationId, user, askedItemsByType);
        // Show each readable item in the order asked; the others are left out without a hint that they exist.
        List<MentionTargetResponse> targetRows = buildTargetResponses(askedItems, readableItems);
        // Record how many items were asked and how many are shown, to explain a short list.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MENTIONS_RESOLVED,
                request.items().size(), targetRows.size());
        return targetRows;
    }

    @Override
    public List<MentionTargetResponse> listMentionTargets(UUID organizationId, User user,
                                                          MentionTargetQueryRequest request) {
        // Record the types and amount asked for, never the search text, because it may hold a name.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.TARGETS_LISTING,
                request.getTypes(), request.getAmount());
        // Decide which kinds of item to search: the ones asked for, or every kind.
        Set<MentionEntityType> searchedTypes = selectSearchedTypes(request.getTypes());
        // Keep only the kinds whose app the caller may open.
        Set<MentionEntityType> openTypes = selectOpenTypes(organizationId, user, searchedTypes);
        // Find the matching items the caller may read, kind by kind.
        List<MentionTargetSummary> matchingTargets = findMatchingTargets(organizationId, user, openTypes, request);
        // Show each match in the order found.
        List<MentionTargetResponse> targetRows = buildTargetRows(matchingTargets);
        // Record which kinds were searched and how many matches are shown, to explain a short list.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.TARGETS_LISTED,
                openTypes, request.getAmount(), targetRows.size());
        return targetRows;
    }

    @Override
    public Map<UUID, List<MentionRow>> listBySources(UUID organizationId, MentionEntityType sourceType,
                                                     Collection<UUID> sourceIds) {
        // Record the kind and number of sources asked about.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.BY_SOURCES_LISTING,
                sourceType, sourceIds.size());
        // Read the mentions of all the sources at once, within the organization only.
        List<EntityMention> mentions = findMentionsOfSources(organizationId, sourceType, sourceIds);
        // Hand each source its own mentions, in position order.
        Map<UUID, List<MentionRow>> mentionsBySource = groupMentionsBySource(mentions);
        // Record how many mentions were read and how many sources have any.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.BY_SOURCES_LISTED,
                sourceType, mentions.size(), mentionsBySource.size());
        return mentionsBySource;
    }

    private Map<MentionEntityType, Set<UUID>> groupSourcesByType(List<EntityMention> mentions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SOURCES_GROUPING,
                mentions.size());
        Map<MentionEntityType, Set<UUID>> sourcesByType = new EnumMap<>(MentionEntityType.class);
        // Group every row's source id under its type, each id once and in row order, so each provider is asked once.
        for (EntityMention mention : mentions) {
            Set<UUID> sourcesOfType = sourcesByType.get(mention.getSourceType());
            // Open a type's set at its first row; the set keeps row order and drops a repeated source.
            if (sourcesOfType == null) {
                sourcesOfType = new LinkedHashSet<>();
                sourcesByType.put(mention.getSourceType(), sourcesOfType);
            }
            sourcesOfType.add(mention.getSourceId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SOURCES_GROUPED,
                sourcesByType.keySet());
        return sourcesByType;
    }

    private Map<MentionEntityType, Set<UUID>> groupAskedItemsByType(Set<MentionKeyRequest> askedItems) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.ITEMS_GROUPING,
                askedItems.size());
        Map<MentionEntityType, Set<UUID>> askedItemsByType = new EnumMap<>(MentionEntityType.class);
        // Group every asked item under its type, in the order asked, so each provider is asked once.
        for (MentionKeyRequest askedItem : askedItems) {
            Set<UUID> itemsOfType = askedItemsByType.get(askedItem.type());
            // Open a type's set at its first item.
            if (itemsOfType == null) {
                itemsOfType = new LinkedHashSet<>();
                askedItemsByType.put(askedItem.type(), itemsOfType);
            }
            itemsOfType.add(askedItem.id());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.ITEMS_GROUPED,
                askedItemsByType.keySet());
        return askedItemsByType;
    }

    private Map<MentionEntityType, Map<UUID, MentionTargetSummary>> resolveReadableByType(
            UUID organizationId, User user, Map<MentionEntityType, Set<UUID>> mentionedItemsByType) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.READABLE_RESOLVING,
                mentionedItemsByType.keySet());
        Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableByType = new EnumMap<>(MentionEntityType.class);
        // Ask each type's provider once for its readable items, so the cost grows with types, not items.
        for (Map.Entry<MentionEntityType, Set<UUID>> entry : mentionedItemsByType.entrySet()) {
            MentionEntityType type = entry.getKey();
            App app = type.findApp().orElse(null);
            // Leave out a type whose app is closed to the caller, without asking its provider.
            if (app != null && !appAccessQueryService.hasAppAccess(organizationId, user.getId(), app)) {
                loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                        MentionQueryServiceLogConstant.TYPE_APP_CLOSED, type, app, entry.getValue().size());
                continue;
            }
            readableByType.put(type, mentionProviderRegistry.findProvider(type)
                    .resolveReadable(user, organizationId, entry.getValue()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.READABLE_RESOLVED,
                readableByType.keySet());
        return readableByType;
    }

    private List<MentionSourceResponse> buildSourceResponses(List<EntityMention> mentions,
            Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableSources) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SOURCE_ROWS_BUILDING,
                mentions.size());
        List<MentionSourceResponse> sourceRows = new ArrayList<>();
        // Build one row per readable source, newest first and dated by its creation time, in recorded order.
        for (EntityMention mention : mentions) {
            MentionTargetSummary source = readableSources.getOrDefault(mention.getSourceType(), Map.of())
                    .get(mention.getSourceId());
            // Leave out a source that is unreadable, deleted or in a closed app; it shows again once readable.
            if (source == null) {
                continue;
            }
            sourceRows.add(entityMentionMapper.toSourceResponse(source, mention.getCreatedAt()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SOURCE_ROWS_BUILT,
                sourceRows.size());
        return sourceRows;
    }

    private List<MentionTargetResponse> buildTargetResponses(Set<MentionKeyRequest> askedItems,
            Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableItems) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.TARGET_ROWS_BUILDING,
                askedItems.size());
        List<MentionTargetResponse> targetRows = new ArrayList<>();
        // Build one row per readable item, in the order asked.
        for (MentionKeyRequest askedItem : askedItems) {
            MentionTargetSummary target = readableItems.getOrDefault(askedItem.type(), Map.of()).get(askedItem.id());
            // Leave out an item that is unknown, unreadable or in a closed app, so the caller cannot tell these apart.
            if (target == null) {
                continue;
            }
            targetRows.add(entityMentionMapper.toTargetResponse(target));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.TARGET_ROWS_BUILT,
                targetRows.size());
        return targetRows;
    }

    private Set<MentionEntityType> selectSearchedTypes(Set<MentionEntityType> requestedTypes) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SEARCHED_TYPES_SELECTING,
                requestedTypes);
        // An enum set keeps the types in their declared order, whatever order they were asked in.
        Set<MentionEntityType> searchedTypes = EnumSet.noneOf(MentionEntityType.class);
        // Naming no type means searching every type.
        if (requestedTypes == null || requestedTypes.isEmpty()) {
            searchedTypes.addAll(EnumSet.allOf(MentionEntityType.class));
        } else {
            searchedTypes.addAll(requestedTypes);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SEARCHED_TYPES_SELECTED,
                searchedTypes);
        return searchedTypes;
    }

    private Set<MentionEntityType> selectOpenTypes(UUID organizationId, User user,
                                                   Set<MentionEntityType> searchedTypes) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.OPEN_TYPES_SELECTING,
                searchedTypes);
        Set<MentionEntityType> openTypes = EnumSet.noneOf(MentionEntityType.class);
        // Check the app of each type; a type that belongs to no app is open to every member.
        for (MentionEntityType type : searchedTypes) {
            App app = type.findApp().orElse(null);
            // Leave out a type whose app is closed to the caller, so its provider is never asked.
            if (app != null && !appAccessQueryService.hasAppAccess(organizationId, user.getId(), app)) {
                loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                        MentionQueryServiceLogConstant.SEARCH_TYPE_APP_CLOSED, type, app);
                continue;
            }
            openTypes.add(type);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.OPEN_TYPES_SELECTED,
                openTypes);
        return openTypes;
    }

    private List<MentionTargetSummary> findMatchingTargets(UUID organizationId, User user,
            Set<MentionEntityType> openTypes, MentionTargetQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MATCHING_TARGETS_FINDING,
                openTypes, request.getAmount());
        List<MentionTargetSummary> matchingTargets = new ArrayList<>();
        // Ask each type's provider once and keep its own order, so the matches stay grouped by type.
        for (MentionEntityType type : openTypes) {
            matchingTargets.addAll(mentionProviderRegistry.findProvider(type)
                    .search(user, organizationId, request.getSearch(), request.getAmount()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MATCHING_TARGETS_FOUND,
                openTypes, matchingTargets.size());
        return matchingTargets;
    }

    private List<MentionTargetResponse> buildTargetRows(List<MentionTargetSummary> matchingTargets) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MATCHING_ROWS_BUILDING,
                matchingTargets.size());
        List<MentionTargetResponse> targetRows = new ArrayList<>();
        // Build one row per match, in the order found.
        for (MentionTargetSummary target : matchingTargets) {
            targetRows.add(entityMentionMapper.toTargetResponse(target));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MATCHING_ROWS_BUILT,
                targetRows.size());
        return targetRows;
    }

    private List<EntityMention> findMentionsOfSources(UUID organizationId, MentionEntityType sourceType,
                                                      Collection<UUID> sourceIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SOURCE_MENTIONS_FINDING,
                sourceType, sourceIds.size());
        List<EntityMention> mentions = new ArrayList<>();
        // Without a source there is nothing to find, so the database is not asked.
        if (!sourceIds.isEmpty()) {
            mentions.addAll(entityMentionRepository
                    .findByOrganizationIdAndSourceTypeAndSourceIdInOrderByPositionAscTargetTypeAscIdAsc(
                            organizationId, sourceType, sourceIds));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SOURCE_MENTIONS_FOUND,
                sourceType, mentions.size());
        return mentions;
    }

    private Map<UUID, List<MentionRow>> groupMentionsBySource(List<EntityMention> mentions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MENTIONS_GROUPING,
                mentions.size());
        Map<UUID, List<MentionRow>> mentionsBySource = new HashMap<>();
        // Add every mention to its source in the order read, so each source keeps the position order.
        for (EntityMention mention : mentions) {
            List<MentionRow> mentionsOfSource = mentionsBySource.get(mention.getSourceId());
            // Open a source's list at its first mention, so a source without mentions gets no entry.
            if (mentionsOfSource == null) {
                mentionsOfSource = new ArrayList<>();
                mentionsBySource.put(mention.getSourceId(), mentionsOfSource);
            }
            mentionsOfSource.add(entityMentionMapper.toRow(mention));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MENTIONS_GROUPED,
                mentionsBySource.size());
        return mentionsBySource;
    }
}
