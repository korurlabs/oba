package com.korur.oba.shrine.device.dto.response.embedded;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;

/**
 * Purpose:
 * One open finding of a Mac: the Kazan ticket opened for a device rule it fails.
 *
 * Bigger picture:
 * The ticket key addresses the ticket page in Kazan, {kazan}/ticket/{ticketKey}, so Ulak links to it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "An open Kazan finding of the Mac")
public record DeviceFindingEmbeddedResponse(

        @Schema(description = "Key of the Kazan ticket, which its page is addressed by",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "OPS-42")
        String ticketKey,

        @Schema(description = "Title of the ticket", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Mac C02XG2JHJG5J fails the device rule FILEVAULT")
        String title,

        @Schema(description = "Device rule the Mac fails", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "FILEVAULT")
        ComplianceDeviceRuleKey ruleKey,

        @Schema(description = "Priority of the ticket", requiredMode = Schema.RequiredMode.REQUIRED, example = "P1")
        TicketPriority priority,

        @Schema(description = "When the ticket was opened", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-22T09:00:00Z")
        Instant openedAt
) {
}
