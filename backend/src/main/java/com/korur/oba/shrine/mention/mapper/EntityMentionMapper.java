package com.korur.oba.shrine.mention.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.mention.constant.service.MentionQueryServiceLogConstant;
import com.korur.oba.shrine.mention.dto.internal.MentionRow;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.dto.response.MentionTargetResponse;
import com.korur.oba.shrine.mention.entity.EntityMention;

/**
 * Purpose:
 * Builds the responses and the new rows of entity mentions from the summaries the mention providers return,
 * and copies stored mentions for the app that owns their source.
 *
 * Bigger picture:
 * Summaries arrive already found readable, so it decides nothing about access; logs never name a label.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class EntityMentionMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(EntityMentionMapper.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Maps a mentionable entity, as its provider summarised it, to the shape the caller sees.
     *
     * Bigger picture:
     * Only copies the summary and derives the app from the type, because a user belongs to no app.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param summary the entity as its provider found it for the caller
     * @return the target with its label, app and in-app path
     */
    public MentionTargetResponse toTargetResponse(MentionTargetSummary summary) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionQueryServiceLogConstant.MAPPING_TARGET,
                summary.type(), summary.id());
        MentionTargetResponse response = MentionTargetResponse.builder()
                .type(summary.type())
                .id(summary.id())
                .label(summary.label())
                .app(summary.type().findApp().orElse(null))
                .path(summary.path())
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionQueryServiceLogConstant.TARGET_MAPPED,
                summary.type(), summary.id());
        return response;
    }

    /**
     * Purpose:
     * Maps an entity that mentions the requested object to a row of the mentioned-in list.
     *
     * Bigger picture:
     * Takes the mention time beside the provider summary, so it builds from summaries and keeps read rules out.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param source      the mentioning entity as its provider found it for the caller
     * @param mentionedAt when the mention was recorded
     * @return the source with the time of the mention
     */
    public MentionSourceResponse toSourceResponse(MentionTargetSummary source, Instant mentionedAt) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionQueryServiceLogConstant.MAPPING_SOURCE,
                source.type(), source.id());
        MentionSourceResponse response = MentionSourceResponse.builder()
                .source(toTargetResponse(source))
                .mentionedAt(mentionedAt)
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionQueryServiceLogConstant.SOURCE_MAPPED,
                source.type(), source.id());
        return response;
    }

    /**
     * Purpose:
     * Maps a readable target of a saved source to a new, unsaved mention row.
     *
     * Bigger picture:
     * The caller sets the position and the broadcast flag, because they depend on the other targets of the text.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param command the source that holds the mention and the user who saved it
     * @param target  the mentioned entity as its provider found it for that user
     * @return the new row with the target's current label, at position 0 and not via a broadcast
     */
    public EntityMention toEntity(MentionSyncCommand command, MentionTargetSummary target) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionQueryServiceLogConstant.MAPPING_MENTION,
                target.type(), target.id());
        EntityMention mention = EntityMention.builder()
                .organizationId(command.organizationId())
                .sourceType(command.sourceType())
                .sourceId(command.sourceId())
                .targetType(target.type())
                .targetId(target.id())
                .createdById(command.actorId())
                .targetLabel(target.label())
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionQueryServiceLogConstant.MENTION_MAPPED,
                target.type(), target.id());
        return mention;
    }

    /**
     * Purpose:
     * Copies a stored mention to the row that the app owning its source reads.
     *
     * Bigger picture:
     * The row keeps the stored label, so {@link MentionRow} states who may show it.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param mention the stored mention
     * @return the mention without its organization, source and author
     */
    public MentionRow toRow(EntityMention mention) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionQueryServiceLogConstant.MAPPING_ROW,
                mention.getTargetType(), mention.getTargetId());
        MentionRow row = new MentionRow(
                mention.getTargetType(),
                mention.getTargetId(),
                mention.getTargetLabel(),
                mention.getPosition(),
                mention.isViaBroadcast(),
                mention.getCreatedAt());

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionQueryServiceLogConstant.ROW_MAPPED,
                mention.getTargetType(), mention.getTargetId());
        return row;
    }
}
