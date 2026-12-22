package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.ticket.constant.service.TicketExpirationQueryServiceLogConstant;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationRemindersResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketExpirationReminder;
import com.korur.oba.apps.kazan.ticket.mapper.TicketExpirationReminderMapper;
import com.korur.oba.apps.kazan.ticket.repository.TicketExpirationReminderRepository;
import com.korur.oba.apps.kazan.ticket.service.TicketExpirationQueryService;
import com.korur.oba.apps.kazan.ticket.validator.TicketExpirationValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link TicketExpirationQueryService}: the read of an expiration ticket's sent and planned reminders.
 *
 * Bigger picture:
 * The planned steps are worked out by {@link TicketExpirationReminderMapper} with the same rules the reminder run
 * of {@link com.korur.oba.apps.kazan.ticket.service.TicketExpirationService} uses, so the read never promises a
 * reminder the run would not send. Every method runs in a read-only transaction, since nothing is written.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TicketExpirationQueryServiceImpl implements TicketExpirationQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketExpirationQueryServiceImpl.class);

    private final TicketExpirationReminderRepository ticketExpirationReminderRepository;
    private final TicketExpirationReminderMapper ticketExpirationReminderMapper;
    private final BoardAccessService boardAccessService;
    private final TicketValidator ticketValidator;
    private final TicketExpirationValidator ticketExpirationValidator;
    private final LoggingService loggingService;

    @Override
    public TicketExpirationRemindersResponse getReminders(User user, UUID organizationId, UUID boardId,
                                                          UUID ticketId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationQueryServiceLogConstant.REMINDERS_READING,
                ticketId, boardId);
        // Whoever may view the board reads its tickets' reminders, as they read the ticket itself.
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER);
        // The live ticket on that board; a deleted or foreign ticket answers not found, as the ticket detail does.
        Ticket ticket = ticketValidator.ensureTicketExists(boardId, ticketId);
        // Only an expiration ticket is reminded of an expiry.
        ticketExpirationValidator.ensureExpirationTicket(ticket);
        // Every reminder sent for the ticket, newest first, also those about an earlier expiry.
        List<TicketExpirationReminder> sentReminders =
                ticketExpirationReminderRepository.findByTicketIdOrderByCreatedAtDescIdDesc(ticketId);
        // The sent reminders and the steps still ahead as the ticket detail shows them, people named without their
        // email address.
        TicketExpirationRemindersResponse reminders = ticketExpirationReminderMapper.toRemindersResponse(ticket,
                sentReminders);
        // Record the outcome with counts only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationQueryServiceLogConstant.REMINDERS_READ,
                ticketId, reminders.sent().size(), reminders.planned().size());
        return reminders;
    }
}
