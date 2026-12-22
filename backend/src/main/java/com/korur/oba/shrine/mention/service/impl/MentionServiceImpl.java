package com.korur.oba.shrine.mention.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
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
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.constant.service.MentionServiceLogConstant;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.dto.internal.MentionToken;
import com.korur.oba.shrine.mention.dto.internal.ParsedMentions;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.event.MentionsAddedEvent;
import com.korur.oba.shrine.mention.helper.MentionParser;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;
import com.korur.oba.shrine.mention.mapper.EntityMentionMapper;
import com.korur.oba.shrine.mention.repository.EntityMentionRepository;
import com.korur.oba.shrine.mention.service.MentionService;

/**
 * Purpose:
 * Stores the mentions of a saved source by comparing the wanted ones with the stored ones; see {@link MentionService}.
 *
 * Bigger picture:
 * A kept mention stays the same row, so its id, creation time and author survive later saves. Readability is asked
 * of app access and each type's provider, by the same rules as in {@link MentionQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class MentionServiceImpl implements MentionService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MentionServiceImpl.class);

    private final EntityMentionRepository entityMentionRepository;
    private final UserQueryService userQueryService;
    private final MentionParser mentionParser;
    private final MentionProviderRegistry mentionProviderRegistry;
    private final AppAccessQueryService appAccessQueryService;
    private final EntityMentionMapper entityMentionMapper;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void syncMentions(MentionSyncCommand command) {
        // Record which source is synced, by type and id only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.MENTIONS_SYNCING,
                command.sourceType(), command.sourceId());
        // Wait for any other save of this source before reading anything, so both cannot start from the same old rows.
        entityMentionRepository.lockSource(String.format(MentionConstant.SYNC_LOCK_KEY, command.organizationId(),
                command.sourceType(), command.sourceId()));
        // Load who saved the source; an unknown or deleted person fails the save.
        User actor = userQueryService.getUserEntityById(command.actorId());
        // Read whom and what the text mentions; everyone and here arrive as the broadcast users of the command.
        ParsedMentions parsedMentions = mentionParser.parse(command.text());
        // A source never mentions itself, so it is known as a target that must be left out.
        MentionToken source = new MentionToken(command.sourceType(), command.sourceId());
        // Pick the targets the text names, bounded so one text cannot store unbounded rows.
        Set<MentionToken> textTargets = selectTextTargets(source, parsedMentions);
        // Note who is mentioned directly, because a broadcast does not change that.
        Set<UUID> namedUsers = selectNamedUsers(parsedMentions.userIds(), command.extraUserIds());
        // Add the users given beside the text, each target once.
        Set<MentionToken> wantedTargets = selectWantedTargets(source, textTargets, command);
        // Gather the wanted targets per kind, so each kind is asked about once.
        Map<MentionEntityType, Set<UUID>> wantedItemsByType = buildWantedItemsByType(wantedTargets);
        // Keep only the targets the actor may open and read.
        Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableTargets =
                findReadableTargets(command.organizationId(), actor, wantedItemsByType);
        // Describe the mentions the source must have after this save.
        Map<MentionToken, EntityMention> wantedMentions =
                buildWantedMentions(command, wantedTargets, readableTargets, namedUsers);
        // Read the mentions the source has now.
        List<EntityMention> storedRows = entityMentionRepository.findByOrganizationIdAndSourceTypeAndSourceId(
                command.organizationId(), command.sourceType(), command.sourceId());
        // Arrange them by target, so they can be compared with the wanted ones.
        Map<MentionToken, EntityMention> storedMentions = buildStoredMentionsByTarget(storedRows);
        // Find the mentions that are no longer wanted.
        List<EntityMention> removedMentions = selectRemovedMentions(storedMentions, wantedMentions);
        // Find the mentions that are not stored yet.
        List<EntityMention> addedMentions = selectAddedMentions(wantedMentions, storedMentions);
        // Refresh the mentions that stay; they remain the same rows.
        int keptMentions = updateKeptMentions(wantedMentions, storedMentions);
        // Remove what the source no longer mentions.
        entityMentionRepository.deleteAll(removedMentions);
        // Store what the source newly mentions.
        entityMentionRepository.saveAll(addedMentions);
        // Announce the users this save newly names, so they can be told once it is committed.
        announceNewlyNamedUsers(command, addedMentions);
        // Record what this save changed, by counts only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.MENTIONS_STORED,
                command.sourceType(), command.sourceId(), addedMentions.size(), keptMentions, removedMentions.size());
        // Record that the sync of this source is complete.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.MENTIONS_SYNCED,
                command.sourceType(), command.sourceId());
    }

    private Set<MentionToken> selectTextTargets(MentionToken source, ParsedMentions parsedMentions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.TEXT_TARGETS_SELECTING,
                parsedMentions.userIds().size(), parsedMentions.entities().size());
        Set<MentionToken> mentionedTargets = new LinkedHashSet<>();
        // Users come first, so the limit leaves out other targets before it leaves out a person.
        for (UUID userId : parsedMentions.userIds()) {
            mentionedTargets.add(new MentionToken(MentionEntityType.USER, userId));
        }
        mentionedTargets.addAll(parsedMentions.entities());
        // The source itself is no target and takes no place under the limit.
        mentionedTargets.remove(source);
        Set<MentionToken> textTargets = new LinkedHashSet<>();
        // Keep the first targets, up to the limit.
        for (MentionToken target : mentionedTargets) {
            // The limit is reached, so every later target is left out.
            if (textTargets.size() == MentionConstant.SYNC_MAX_TEXT_TARGETS) {
                break;
            }
            textTargets.add(target);
        }
        int leftOutTargets = mentionedTargets.size() - textTargets.size();
        // Say how many targets the limit left out, to explain a mention that is missing.
        if (leftOutTargets > 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.TEXT_TARGETS_LEFT_OUT,
                    source.type(), source.id(), leftOutTargets, MentionConstant.SYNC_MAX_TEXT_TARGETS);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.TEXT_TARGETS_SELECTED,
                textTargets.size());
        return textTargets;
    }

    private Set<UUID> selectNamedUsers(List<UUID> textUsers, List<UUID> extraUsers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.NAMED_USERS_SELECTING,
                textUsers.size(), extraUsers.size());
        // Every user in the text counts, also one past the limit, who can still be stored through the broadcast.
        Set<UUID> namedUsers = new LinkedHashSet<>(textUsers);
        namedUsers.addAll(extraUsers);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.NAMED_USERS_SELECTED,
                namedUsers.size());
        return namedUsers;
    }

    private Set<MentionToken> selectWantedTargets(MentionToken source, Set<MentionToken> textTargets,
                                                  MentionSyncCommand command) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.WANTED_TARGETS_SELECTING,
                textTargets.size(), command.extraUserIds().size(), command.broadcastUserIds().size());
        // The set keeps a target at its first place, so a user has one mention however often they are given.
        Set<MentionToken> wantedTargets = new LinkedHashSet<>(textTargets);
        // Place the extra users after the targets of the text.
        for (UUID userId : command.extraUserIds()) {
            wantedTargets.add(new MentionToken(MentionEntityType.USER, userId));
        }
        // Place the users a broadcast reaches last.
        for (UUID userId : command.broadcastUserIds()) {
            wantedTargets.add(new MentionToken(MentionEntityType.USER, userId));
        }
        // The extra or broadcast users can hold the source itself, which is never its own target.
        wantedTargets.remove(source);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.WANTED_TARGETS_SELECTED,
                wantedTargets.size());
        return wantedTargets;
    }

    private Map<MentionEntityType, Set<UUID>> buildWantedItemsByType(Set<MentionToken> wantedTargets) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.WANTED_ITEMS_GROUPING,
                wantedTargets.size());
        Map<MentionEntityType, Set<UUID>> wantedItemsByType = new EnumMap<>(MentionEntityType.class);
        // Group every wanted target under its type, so each provider is asked once.
        for (MentionToken target : wantedTargets) {
            Set<UUID> itemsOfType = wantedItemsByType.get(target.type());
            // Open a type's set at its first target.
            if (itemsOfType == null) {
                itemsOfType = new LinkedHashSet<>();
                wantedItemsByType.put(target.type(), itemsOfType);
            }
            itemsOfType.add(target.id());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.WANTED_ITEMS_GROUPED,
                wantedItemsByType.keySet());
        return wantedItemsByType;
    }

    private Map<MentionEntityType, Map<UUID, MentionTargetSummary>> findReadableTargets(
            UUID organizationId, User actor, Map<MentionEntityType, Set<UUID>> wantedItemsByType) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.READABLE_TARGETS_FINDING,
                wantedItemsByType.keySet());
        Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableByType = new EnumMap<>(MentionEntityType.class);
        // Ask each type's provider once for its readable targets, so the cost grows with types, not targets.
        for (Map.Entry<MentionEntityType, Set<UUID>> entry : wantedItemsByType.entrySet()) {
            MentionEntityType type = entry.getKey();
            App app = type.findApp().orElse(null);
            // Leave out a type whose app is closed to the actor, without asking its provider.
            if (app != null && !appAccessQueryService.hasAppAccess(organizationId, actor.getId(), app)) {
                loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                        MentionServiceLogConstant.TYPE_APP_CLOSED, type, app, entry.getValue().size());
                continue;
            }
            readableByType.put(type, mentionProviderRegistry.findProvider(type)
                    .resolveReadable(actor, organizationId, entry.getValue()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.READABLE_TARGETS_FOUND,
                readableByType.keySet());
        return readableByType;
    }

    private Map<MentionToken, EntityMention> buildWantedMentions(MentionSyncCommand command,
            Set<MentionToken> wantedTargets, Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableTargets,
            Set<UUID> namedUsers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.WANTED_MENTIONS_BUILDING,
                wantedTargets.size());
        Map<MentionToken, EntityMention> wantedMentions = new LinkedHashMap<>();
        Map<MentionEntityType, Integer> nextPositions = new EnumMap<>(MentionEntityType.class);
        // Build one mention per readable target, in the order wanted.
        for (MentionToken target : wantedTargets) {
            MentionTargetSummary summary = readableTargets.getOrDefault(target.type(), Map.of()).get(target.id());
            // Leave out a target that is unknown, unreadable or in a closed app; it takes no position.
            if (summary == null) {
                continue;
            }
            EntityMention mention = entityMentionMapper.toEntity(command, summary);
            int position = nextPositions.getOrDefault(target.type(), 0);
            mention.setPosition(position);
            nextPositions.put(target.type(), position + 1);
            // A user nobody named can only come from the broadcast; any other kind of target is always named.
            mention.setViaBroadcast(target.type() == MentionEntityType.USER && !namedUsers.contains(target.id()));
            wantedMentions.put(target, mention);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.WANTED_MENTIONS_BUILT,
                wantedMentions.size());
        return wantedMentions;
    }

    private Map<MentionToken, EntityMention> buildStoredMentionsByTarget(List<EntityMention> storedRows) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.STORED_MENTIONS_GROUPING,
                storedRows.size());
        Map<MentionToken, EntityMention> storedMentions = new LinkedHashMap<>();
        // Put every stored mention under its target; a source holds a target only once.
        for (EntityMention storedMention : storedRows) {
            storedMentions.put(new MentionToken(storedMention.getTargetType(), storedMention.getTargetId()),
                    storedMention);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.STORED_MENTIONS_GROUPED,
                storedMentions.size());
        return storedMentions;
    }

    private List<EntityMention> selectRemovedMentions(Map<MentionToken, EntityMention> storedMentions,
                                                      Map<MentionToken, EntityMention> wantedMentions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.REMOVED_MENTIONS_SELECTING,
                storedMentions.size(), wantedMentions.size());
        List<EntityMention> removedMentions = new ArrayList<>();
        // Pick every stored mention whose target is no longer wanted.
        for (Map.Entry<MentionToken, EntityMention> stored : storedMentions.entrySet()) {
            // A target that is still wanted keeps its mention.
            if (!wantedMentions.containsKey(stored.getKey())) {
                removedMentions.add(stored.getValue());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.REMOVED_MENTIONS_SELECTED,
                removedMentions.size());
        return removedMentions;
    }

    private List<EntityMention> selectAddedMentions(Map<MentionToken, EntityMention> wantedMentions,
                                                    Map<MentionToken, EntityMention> storedMentions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.ADDED_MENTIONS_SELECTING,
                wantedMentions.size(), storedMentions.size());
        List<EntityMention> addedMentions = new ArrayList<>();
        // Pick every wanted mention whose target is not stored; a second row for a stored target would be refused.
        for (Map.Entry<MentionToken, EntityMention> wanted : wantedMentions.entrySet()) {
            // A target that is already stored keeps its row and is updated instead.
            if (!storedMentions.containsKey(wanted.getKey())) {
                addedMentions.add(wanted.getValue());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.ADDED_MENTIONS_SELECTED,
                addedMentions.size());
        return addedMentions;
    }

    private int updateKeptMentions(Map<MentionToken, EntityMention> wantedMentions,
                                   Map<MentionToken, EntityMention> storedMentions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.KEPT_MENTIONS_UPDATING,
                wantedMentions.size(), storedMentions.size());
        int keptMentions = 0;
        // Bring every stored mention that is still wanted up to date.
        for (Map.Entry<MentionToken, EntityMention> wanted : wantedMentions.entrySet()) {
            EntityMention storedMention = storedMentions.get(wanted.getKey());
            // A target without a stored mention is new and has nothing to update.
            if (storedMention == null) {
                continue;
            }
            // Only what a save can change is copied; equal values write nothing, and the first author stays.
            storedMention.setTargetLabel(wanted.getValue().getTargetLabel());
            storedMention.setPosition(wanted.getValue().getPosition());
            storedMention.setViaBroadcast(wanted.getValue().isViaBroadcast());
            keptMentions++;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.KEPT_MENTIONS_UPDATED,
                keptMentions);
        return keptMentions;
    }

    private void announceNewlyNamedUsers(MentionSyncCommand command, List<EntityMention> addedMentions) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.NEW_USERS_ANNOUNCING,
                addedMentions.size());
        List<UUID> newlyNamedUsers = new ArrayList<>();
        // Pick the people among the added mentions, in the order of the source.
        for (EntityMention mention : addedMentions) {
            // Someone only a broadcast reached was not named, and any other kind of target is not a person.
            if (mention.getTargetType() == MentionEntityType.USER && !mention.isViaBroadcast()) {
                newlyNamedUsers.add(mention.getTargetId());
            }
        }
        // A save that names nobody new has nothing to announce.
        if (!newlyNamedUsers.isEmpty()) {
            applicationEventPublisher.publishEvent(new MentionsAddedEvent(command.organizationId(),
                    command.sourceType(), command.sourceId(), command.actorId(), newlyNamedUsers));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionServiceLogConstant.NEW_USERS_ANNOUNCED,
                newlyNamedUsers.size());
    }
}
