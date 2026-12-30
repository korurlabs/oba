package com.korur.oba.apps.skills.agentwork.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequestDelivery;

/**
 * Repository interface for {@link AgentPullRequestDelivery} entity database operations.
 */
@Repository
public interface AgentPullRequestDeliveryRepository extends JpaRepository<AgentPullRequestDelivery, UUID> {

    /**
     * Records that a delivery changed a pull request, unless it was recorded before. A concurrent
     * insert of the same delivery waits for the other transaction and then records nothing, so a
     * delivery that GitHub sends twice at once is applied once.
     *
     * @param githubDeliveryId   GitHub's ID of the delivery
     * @param event              GitHub's event name
     * @param receivedAt         the moment the delivery is applied
     * @param organizationId     organization that owns the GitHub integration
     * @param agentPullRequestId the pull request row the delivery changes
     * @return 1 when the delivery was recorded now, 0 when it was recorded before
     */
    @Modifying
    @Query(value = """
            INSERT INTO skills.agent_pull_request_deliveries
                (id, github_delivery_id, event, received_at, organization_id, agent_pull_request_id, created_at,
                 updated_at)
            VALUES (gen_random_uuid(), :githubDeliveryId, :event, :receivedAt, :organizationId, :agentPullRequestId,
                    now(), now())
            ON CONFLICT ON CONSTRAINT agent_pull_request_deliveries_github_delivery_id_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("githubDeliveryId") String githubDeliveryId,
                       @Param("event") String event,
                       @Param("receivedAt") Instant receivedAt,
                       @Param("organizationId") UUID organizationId,
                       @Param("agentPullRequestId") UUID agentPullRequestId);
}
