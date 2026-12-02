package com.korur.oba.apps.kazan.pullrequestapproval.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.entity.PullRequestPusher;

/**
 * Repository interface for PullRequestPusher entity database operations.
 */
@Repository
public interface PullRequestPusherRepository extends JpaRepository<PullRequestPusher, UUID>,
        JpaSpecificationExecutor<PullRequestPusher> {

    /**
     * Lists the GitHub logins that opened or pushed to one pull request, each
     * once, as GitHub wrote them. The repository is compared ignoring case,
     * as GitHub compares names: a delivery names it as GitHub spells it, the
     * approval list as an administrator typed it, and a pusher missed over a
     * difference in case would pass the four-eyes check.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return the logins, sorted; empty when no delivery was recorded
     */
    @Query(value = """
            SELECT DISTINCT p.sender_login FROM kazan.pull_request_pushers p
            WHERE p.organization_id = :organizationId
              AND lower(p.repository_full_name) = lower(:repositoryFullName)
              AND p.pr_number = :number
            ORDER BY p.sender_login
            """, nativeQuery = true)
    List<String> findSenderLogins(@Param("organizationId") UUID organizationId,
                                  @Param("repositoryFullName") String repositoryFullName,
                                  @Param("number") int number);

    /**
     * Records the sender of one pull request delivery, unless the delivery was recorded before. A
     * concurrent insert of the same delivery waits for the other transaction and then records
     * nothing, so a redelivery stores the pusher once.
     *
     * @param githubDeliveryId   GitHub's ID of the delivery
     * @param repositoryFullName repository as "owner/name", as GitHub spelled it in the delivery
     * @param number             pull request number
     * @param action             the delivery's action, OPENED or SYNCHRONIZE
     * @param senderLogin        the login of the delivery's sender
     * @param headSha            the head commit the delivery reported
     * @param receivedAt         the moment Kazan received the delivery
     * @param organizationId     organization that owns the GitHub integration
     * @return 1 when the pusher was recorded now, 0 when the delivery was recorded before
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.pull_request_pushers
                (id, repository_full_name, pr_number, sender_login, head_sha, github_delivery_id, action, received_at,
                 organization_id, created_at, updated_at)
            VALUES (gen_random_uuid(), :repositoryFullName, :number, :senderLogin, :headSha, :githubDeliveryId,
                    CAST(:action AS kazan_pull_request_pusher_action_enum), :receivedAt, :organizationId, now(), now())
            ON CONFLICT ON CONSTRAINT pull_request_pushers_github_delivery_id_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("githubDeliveryId") String githubDeliveryId,
                       @Param("repositoryFullName") String repositoryFullName,
                       @Param("number") int number,
                       @Param("action") String action,
                       @Param("senderLogin") String senderLogin,
                       @Param("headSha") String headSha,
                       @Param("receivedAt") Instant receivedAt,
                       @Param("organizationId") UUID organizationId);
}
