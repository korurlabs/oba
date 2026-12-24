package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Keeps the mail accounts of an organization's members in line with their memberships.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface MailAccountService {

    /**
     * Queues the mail accounts of everybody in an organization, for the members who joined before it had a mail
     * domain. Asking again is safe: an account that is in line stays as it is.
     *
     * @param organizationId the organization
     * @param user           the administrator who asked
     * @return how many members were queued
     * @throws ValidationException VAL_NO_MAIL_DOMAIN for an organization without a mail domain
     * @throws ServiceUnavailableException UPS_MAIL_UNAVAILABLE while Oba has no key to manage accounts with
     */
    int queueAccounts(UUID organizationId, User user);

    /**
     * Queues the mail accounts of everybody in every organization with a mail domain. Nothing happens while Oba has
     * no key to manage them with.
     */
    void queueAllAccounts();

    /**
     * Brings one member's mail account in line with their membership as it is now: an active member who is
     * more than a guest has one open account, at their present address. Every other account of theirs is blocked, also
     * one at an earlier address. Doing it twice changes nothing.
     *
     * @param organizationId the organization
     * @param userId         the member, who may have left
     */
    void syncAccount(UUID organizationId, UUID userId);
}
