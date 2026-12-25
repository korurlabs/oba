package com.korur.oba.apps.mail.service;

// 3. Java SDK
import java.util.UUID;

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
     * @param organizationId the organization
     * @param userId         the member, who may have left
     */
    void syncAccount(UUID organizationId, UUID userId);
}
