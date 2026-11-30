package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The caller of the GitHub webhook: GitHub, proven by a signature that matched the webhook
 * secret. The organization is the one configured with the installation, so a delivery never
 * chooses the organization its activity is reported to.
 *
 * @param organizationId the organization the installation serves
 */
public record GithubWebhookPrincipal(UUID organizationId) {
}
