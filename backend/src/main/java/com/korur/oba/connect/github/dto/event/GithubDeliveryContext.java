package com.korur.oba.connect.github.dto.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * What every event of a webhook delivery carries: where it comes from and who caused it. The
 * organization is the configured one of the installation, never a value of the delivery.
 *
 * @param organizationId     the organization the installation serves
 * @param deliveryId         GitHub's X-GitHub-Delivery GUID, the same for a redelivery, so a listener can tell a repeat
 * @param action             GitHub's action, for example "opened", "submitted", "created" or "completed"
 * @param repositoryFullName the repository's "owner/name"
 * @param senderLogin        the login of the account that caused the delivery
 * @param senderType         that account's type, "User" or "Bot"
 */
public record GithubDeliveryContext(
        UUID organizationId,
        String deliveryId,
        String action,
        String repositoryFullName,
        String senderLogin,
        String senderType
) {
}
