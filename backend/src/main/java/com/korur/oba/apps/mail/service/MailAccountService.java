package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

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
     * Brings one member's mail account in line with their membership as it is now: an active member who is
     * more than a guest has one open account, at their present address. Every other account of theirs is blocked, also
     * one at an earlier address. Doing it twice changes nothing.
     *
     * Where mailboxes have a domain of their own, this makes no new account: only the member's sign-in tells which
     * mailbox they can open, see {@link #openAccount}. One that is there already is kept in line like any other.
     *
     * @param organizationId the organization
     * @param userId         the member, who may have left
     */
    void syncAccount(UUID organizationId, UUID userId);

    /**
     * Tells whether Oba opened an account for a member before, in the mail domain of the organization.
     *
     * @param organizationId the organization
     * @param userId         the member
     * @return whether it did, at whatever address
     */
    boolean hasAccount(UUID organizationId, UUID userId);

    /**
     * Gives a member their account at their first visit, or opens the one that is there. The caller has checked that
     * their sign-in names this mailbox. Several requests of one visit can ask at once and all end with the same
     * account. Somebody who may have no mail gets none.
     *
     * @param organizationId the organization
     * @param userId         the member
     * @throws InternalProcessException INT_ACCOUNT_TAKEN when the account at their address was opened for somebody else
     * @throws BadGatewayException      when the mail server cannot be reached or refuses it
     */
    void openAccount(UUID organizationId, UUID userId);
}
