package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailAccountSyncResponse;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Queues the mail accounts of many members at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public interface MailAccountQueueService {

    /**
     * Queues the mail accounts of everybody in an organization, for the members who joined before it had a mail
     * domain. Asking again is safe: an account that is in line stays as it is.
     *
     * @param organizationId the organization
     * @param user           the administrator who asked
     * @return how many members were queued
     * @throws ValidationException         VAL_NO_MAIL_DOMAIN for an organization without a mail domain
     * @throws ServiceUnavailableException UPS_MAIL_UNAVAILABLE while Oba has no key to manage accounts with
     */
    MailAccountSyncResponse queueAccounts(UUID organizationId, User user);

    /**
     * Queues the mail accounts of everybody in every organization with a mail domain. Nothing happens while Oba has no
     * key to manage them with: most installations have no mail server.
     */
    void queueAllAccounts();
}
