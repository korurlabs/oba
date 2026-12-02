package com.korur.oba.apps.kazan.pullrequestapproval.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestPusherAction;

/**
 * Write operations on the recorded pushers of pull requests: the accounts GitHub reported as the
 * sender of a delivery that opened a pull request or pushed to it. The approval check refuses
 * each of them, so the account that put a commit on the head never approves it alone.
 */
public interface PullRequestPusherService {

    /**
     * Records the sender of one opened or synchronize delivery, for every pull request of the
     * installation, linked to a ticket or not, so a repository listed for approvals later still
     * knows who pushed before. The repository is stored as GitHub spelled it. A delivery recorded
     * before, a redelivery among them, stores nothing.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param githubDeliveryId   GitHub's ID of the delivery
     * @param repositoryFullName repository as "owner/name", as GitHub spelled it
     * @param number             pull request number
     * @param action             OPENED or SYNCHRONIZE
     * @param senderLogin        the login of the delivery's sender
     * @param headSha            the head commit the delivery reported
     * @return true when the pusher was recorded now, false when the delivery was recorded before
     */
    boolean recordPusher(UUID organizationId, String githubDeliveryId, String repositoryFullName, int number,
                         PullRequestPusherAction action, String senderLogin, String headSha);
}
