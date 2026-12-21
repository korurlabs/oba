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
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.dto.response.MentionTargetResponse;

/**
 * Purpose:
 * Builds the responses of entity mentions from the summaries the mention providers return.
 *
 * Bigger picture:
 * Summaries arrive already found readable, so it decides nothing about access; logs never name a label.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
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
     * Takes two values where a mapper usually takes one: the source is built from its provider's summary,
     * and passing the mention time beside it keeps the provider calls and their read rules in the service.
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
}
