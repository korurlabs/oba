package com.korur.oba.shrine.mention.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.EnumMap;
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
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.dto.request.MentionedInQueryRequest;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;
import com.korur.oba.shrine.mention.mapper.EntityMentionMapper;
import com.korur.oba.shrine.mention.provider.MentionProvider;
import com.korur.oba.shrine.mention.repository.EntityMentionRepository;
import com.korur.oba.shrine.mention.service.MentionQueryService;
import com.korur.oba.shrine.mention.validator.MentionValidator;

/**
 * Purpose:
 * Reads which objects mention a given object; see {@link MentionQueryService}.
 *
 * Bigger picture:
 * Readability is asked of app access and each type's provider, never of another domain's repository.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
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
                resolveReadableSources(organizationId, user, sourcesByType);
        // Show each readable mention in the order it was recorded, newest first.
        List<MentionSourceResponse> sourceRows = buildSourceResponses(mentions, readableSources);
        // Record how many rows were read and how many sources are shown, to explain a short list.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.MENTIONED_IN_LISTED,
                request.getType(), request.getId(), mentions.size(), sourceRows.size());
        return sourceRows;
    }

    // Groups the source ids by type, each id once, in row order.
    private Map<MentionEntityType, Set<UUID>> groupSourcesByType(List<EntityMention> mentions) {
        Map<MentionEntityType, Set<UUID>> sourcesByType = new EnumMap<>(MentionEntityType.class);
        for (EntityMention mention : mentions) {
            Set<UUID> sourcesOfType = sourcesByType.get(mention.getSourceType());
            if (sourcesOfType == null) {
                sourcesOfType = new LinkedHashSet<>();
                sourcesByType.put(mention.getSourceType(), sourcesOfType);
            }
            sourcesOfType.add(mention.getSourceId());
        }
        return sourcesByType;
    }

    // Finds readable sources with one provider call per type, skipping a type whose app is closed to the caller.
    private Map<MentionEntityType, Map<UUID, MentionTargetSummary>> resolveReadableSources(
            UUID organizationId, User user, Map<MentionEntityType, Set<UUID>> sourcesByType) {
        Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableSources =
                new EnumMap<>(MentionEntityType.class);
        for (Map.Entry<MentionEntityType, Set<UUID>> entry : sourcesByType.entrySet()) {
            MentionEntityType type = entry.getKey();
            Set<UUID> sourceIds = entry.getValue();
            App app = type.findApp().orElse(null);
            if (app != null && !appAccessQueryService.hasAppAccess(organizationId, user.getId(), app)) {
                loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                        MentionQueryServiceLogConstant.SOURCE_TYPE_APP_CLOSED, type, app, sourceIds.size());
                continue;
            }
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SOURCES_RESOLVING,
                    type, sourceIds.size());
            MentionProvider provider = mentionProviderRegistry.findProvider(type);
            Map<UUID, MentionTargetSummary> readableOfType = provider.resolveReadable(user, organizationId, sourceIds);
            readableSources.put(type, readableOfType);
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MentionQueryServiceLogConstant.SOURCES_RESOLVED,
                    type, readableOfType.size());
        }
        return readableSources;
    }

    // Builds one response per row whose source is readable, in row order, dated by the row creation time.
    private List<MentionSourceResponse> buildSourceResponses(List<EntityMention> mentions,
            Map<MentionEntityType, Map<UUID, MentionTargetSummary>> readableSources) {
        List<MentionSourceResponse> sourceRows = new ArrayList<>();
        for (EntityMention mention : mentions) {
            Map<UUID, MentionTargetSummary> readableOfType = readableSources.get(mention.getSourceType());
            if (readableOfType == null) {
                continue;
            }
            MentionTargetSummary source = readableOfType.get(mention.getSourceId());
            if (source == null) {
                continue;
            }
            sourceRows.add(entityMentionMapper.toSourceResponse(source, mention.getCreatedAt()));
        }
        return sourceRows;
    }
}
