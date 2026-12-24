package com.korur.oba.apps.kazan.compliance.dto.internal;

// 2. Third-party
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;

/**
 * Purpose:
 * Holds one open device finding of a Mac: the Kazan ticket opened for a device rule the Mac fails.
 *
 * Bigger picture:
 * Ulak shows these on its device page and links each to its ticket in Kazan, whose ticket page is addressed by the
 * ticket key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param ticketKey the key of the Kazan ticket, such as OBA-42
 * @param title     the title of the ticket
 * @param ruleKey   the rule the Mac fails
 * @param priority  the priority of the ticket
 * @param openedAt  when the ticket was opened
 */
@Builder
public record ComplianceDeviceFindingInternal(

        // The key of the Kazan ticket, which its page is addressed by.
        String ticketKey,

        // The title of the ticket.
        String title,

        // The rule the Mac fails.
        ComplianceDeviceRuleKey ruleKey,

        // The priority of the ticket.
        TicketPriority priority,

        // When the ticket was opened.
        Instant openedAt
) {
}
