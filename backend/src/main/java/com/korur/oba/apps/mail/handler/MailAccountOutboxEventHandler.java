package com.korur.oba.apps.mail.handler;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailAccountSyncPayload;
import com.korur.oba.apps.mail.service.MailAccountService;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.handler.OutboxEventHandler;
import com.korur.oba.dojo.util.JsonUtil;

/**
 * Handles the outbox events for the mail server. A failure leaves the event queued and it is tried again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class MailAccountOutboxEventHandler implements OutboxEventHandler {

    private final MailAccountService mailAccountService;
    private final MailboxValidator mailboxValidator;

    @Override
    public boolean supports(ConnectOutboxSystem connectOutboxSystem) {
        return ConnectOutboxSystem.STALWART.equals(connectOutboxSystem);
    }

    @Override
    public void handle(OutboxEvent event) {
        // No other event goes to the mail server
        mailboxValidator.ensureMailAccountSync(event);
        // Whose account it is
        MailAccountSyncPayload payload = JsonUtil.fromJson(event.getPayload(), MailAccountSyncPayload.class);
        // A failure goes up to the outbox, which tries again
        mailAccountService.syncAccount(payload.organizationId(), payload.userId());
    }
}
