package com.korur.oba.connect.github.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.dto.response.GithubWebhookResponse;

/**
 * Turns a signed GitHub webhook delivery into a neutral application event. The connector decides
 * nothing about tickets or runs: it reads the delivery, checks it reports on the configured
 * installation, and publishes one event of {@link com.korur.oba.connect.github.dto.event} for the
 * listeners of the apps to act on.
 */
public interface GithubWebhookService {

    /**
     * Reads one delivery and publishes its event. An event the App does not act on, a delivery of
     * another installation and a comment on an issue that is no pull request publish nothing and are
     * answered as received, so GitHub does not mark them failed.
     *
     * The delivery id is checked first, before the event is read, because the signature does not
     * cover the X-GitHub-Delivery header and the id is what tells a redelivery from a new event. It is
     * checked only after the signature: the webhook chain answers every unsigned request 401 before
     * this runs, whatever its headers, so a caller without the secret cannot tell which check failed.
     *
     * @param organizationId the organization of the installation, from the principal of the signature
     * @param event          GitHub's X-GitHub-Event value
     * @param deliveryId     GitHub's X-GitHub-Delivery GUID, nullable when the header is missing
     * @param body           the raw body whose signature was checked
     * @return the event and whether an application event was published
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException when the delivery id is
     *         missing or no GUID (GHB_API_002), or the body of a subscribed event is no JSON of that
     *         event (GHB_API_001)
     */
    GithubWebhookResponse receiveDelivery(UUID organizationId, String event, String deliveryId, byte[] body);
}
