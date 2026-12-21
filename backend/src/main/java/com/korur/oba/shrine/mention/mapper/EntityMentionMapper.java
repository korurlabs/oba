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
 * A summary reaches this mapper only after its provider found it readable for the caller, so the
 * mapper decides nothing about access. The app of a target follows from its type. Log lines name
 * types and ids only, never a label, because a label can hold a person's name or email.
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
     * The summary has already passed its provider's read check, so this method only copies it and
     * derives the app from the type, because a user belongs to no app.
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

        // The app is not stored on the summary: it follows from the type, and a user belongs to no app.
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
     * This method takes two values where a mapper usually takes one. The source is built from the
     * summary its provider returned, and the provider call that produces it holds the read rules of
     * that kind of entity. Passing the time of the mention in beside the summary keeps those provider
     * calls in the service, so the mapper only copies what it is given.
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

        // The source is shown the same way as any mention target.
        MentionSourceResponse response = MentionSourceResponse.builder()
                .source(toTargetResponse(source))
                .mentionedAt(mentionedAt)
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MentionQueryServiceLogConstant.SOURCE_MAPPED,
                source.type(), source.id());
        return response;
    }
}
