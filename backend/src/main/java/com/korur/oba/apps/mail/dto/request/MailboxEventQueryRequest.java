package com.korur.oba.apps.mail.dto.request;

// 1. Framework-level
import org.springframework.format.annotation.DateTimeFormat;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.time.Instant;
import java.time.ZoneId;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;

/**
 * Query of the events of a period. The client names its first and last moment, because only it knows when the
 * viewer's day begins. There are no pages: a calendar shows its whole period at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
@Getter
@Setter
@NoArgsConstructor
public class MailboxEventQueryRequest {

    @Schema(description = "When the period starts", example = "2026-12-27T21:00:00Z",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = MailboxConstant.PERIOD_START_REQUIRED_MESSAGE)
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant from;

    @Schema(description = "When the period ends, at most 8 days later; what starts then is no part of it",
            example = "2027-01-03T21:00:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = MailboxConstant.PERIOD_END_REQUIRED_MESSAGE)
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant to;

    @Schema(description = "The user's time zone, which says when an event of whole days begins",
            example = "Europe/Istanbul", defaultValue = "UTC", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @NotNull(message = MailboxConstant.TIME_ZONE_REQUIRED_MESSAGE)
    private ZoneId timeZone = ZoneId.of("UTC");
}
