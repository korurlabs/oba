package com.korur.oba.apps.kazan.ticket.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Objects;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketExpirationRequest;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks the expiration details a ticket create or update sends, and that a ticket has expiry reminders to read.
 *
 * Bigger picture:
 * Only an EXPIRATION ticket carries expiration details, and it always does, since its reminders run from them. A
 * type change into or out of EXPIRATION is refused earlier by {@link TicketValidator#ensureTicketKindUnchanged}.
 * The asset that expires must be an active inventory asset of the ticket's organization. Kept apart from
 * {@link TicketValidator}, which the ticket query service uses, so the ticket reads gain no dependency on this
 * write path.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class TicketExpirationValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketExpirationValidator.class);

    // Answers which asset IDs are active inventory assets of the organization.
    private final ComplianceAssetQueryService assetQueryService;

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Refuses expiration details on a ticket that is no EXPIRATION ticket, and an EXPIRATION ticket without them.
     *
     * Bigger picture:
     * A create and a full update send them alike, so a missing one is never filled from the stored details.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param type       the ticket's type once the write is applied
     * @param expiration the expiration details the write sends, or null
     * @throws ValidationException 422 KAZ_VAL_117 for details on another type, 422 KAZ_VAL_116 for an EXPIRATION
     *                             ticket without them
     */
    public void ensureExpirationDetailsMatchType(TicketType type, TicketExpirationRequest expiration) {
        // Another type carries no expiration details at all.
        if (type != TicketType.EXPIRATION && expiration != null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    TicketExceptionLogConstant.TICKET_EXPIRATION_NOT_ALLOWED, type);
            throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_EXPIRATION_NOT_ALLOWED);
        }
        // An EXPIRATION ticket is reminded from its expiry, so it cannot be without its details.
        if (type == TicketType.EXPIRATION && expiration == null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_EXPIRATION_REQUIRED);
            throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_EXPIRATION_REQUIRED);
        }
    }

    /**
     * Purpose:
     * Refuses an asset that is no active inventory asset of the organization.
     *
     * Bigger picture:
     * A renewal always points at an asset an auditor finds in the inventory.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the ticket
     * @param expiration     the expiration details the write sends; null, or without an asset, needs no check
     * @throws ValidationException 422 KAZ_VAL_118
     */
    public void ensureAssetUsable(UUID organizationId, TicketExpirationRequest expiration) {
        // A write without expiration details, or one that names no asset, needs no read.
        if (expiration == null || expiration.assetId() == null) {
            return;
        }
        List<ComplianceAsset> linkableAssets = assetQueryService.getLinkableEntitiesByIds(organizationId,
                List.of(expiration.assetId()));
        // The asset is an active inventory asset of the organization, so the ticket may name it.
        if (!linkableAssets.isEmpty()) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                TicketExceptionLogConstant.TICKET_EXPIRATION_ASSET_NOT_FOUND, expiration.assetId(), organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_EXPIRATION_ASSET_NOT_FOUND);
    }

    /**
     * Purpose:
     * Refuses an asset an update names in place of the stored one when it is no active inventory asset of the
     * organization.
     *
     * Bigger picture:
     * A full update sends the expiration details back every time, so the asset the ticket already names stays
     * without a check, also once it is retired.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId    the organization of the ticket
     * @param expiration        the expiration details the update sends; null, or without an asset, needs no check
     * @param storedExpiration  the expiration details stored on the ticket; null when it has none
     * @throws ValidationException 422 KAZ_VAL_118
     */
    public void ensureChangedAssetUsable(UUID organizationId, TicketExpirationRequest expiration,
            TicketExpiration storedExpiration) {
        // The update keeps the asset the ticket already names.
        if (expiration != null && storedExpiration != null
                && Objects.equals(expiration.assetId(), storedExpiration.getAssetId())) {
            return;
        }
        ensureAssetUsable(organizationId, expiration);
    }

    /**
     * Purpose:
     * Refuses the reminders read of a ticket that is no EXPIRATION ticket.
     *
     * Bigger picture:
     * Only that type has an expiry to be reminded of, so any other ticket has no reminders to show.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param ticket the stored ticket
     * @throws ValidationException 422 KAZ_VAL_119
     */
    public void ensureExpirationTicket(Ticket ticket) {
        // An EXPIRATION ticket always holds its expiration details, so its reminders can be read.
        if (ticket.getType() == TicketType.EXPIRATION && ticket.getExpiration() != null) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_NOT_EXPIRATION,
                ticket.getId(), ticket.getType());
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_NOT_EXPIRATION);
    }
}
