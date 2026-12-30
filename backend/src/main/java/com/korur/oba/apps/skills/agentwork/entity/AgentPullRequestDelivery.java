package com.korur.oba.apps.skills.agentwork.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity recording one GitHub webhook delivery that changed a pull request an
 * agent run opened. The delivery ID is unique and the row is written in the
 * transaction that applies the delivery, so a redelivery of the same delivery
 * changes nothing twice.
 */
@Entity
@Table(name = "agent_pull_request_deliveries", schema = "skills")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@RequiredArgsConstructor
public class AgentPullRequestDelivery extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the GitHub integration the delivery came through.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Pull request row the delivery changed.
     */
    @Column(name = "agent_pull_request_id", nullable = false, updatable = false)
    private UUID agentPullRequestId;

    /**
     * GitHub's ID of the delivery.
     */
    @Column(name = "github_delivery_id", length = AgentPullRequestConstant.MAX_DELIVERY_ID_LENGTH, nullable = false,
            updatable = false)
    private String githubDeliveryId;

    /**
     * GitHub's event name of the delivery, for example "pull_request".
     */
    @Column(name = "event", length = AgentPullRequestConstant.MAX_EVENT_LENGTH, nullable = false, updatable = false)
    private String event;

    /**
     * Time Skills applied the delivery.
     */
    @Column(name = "received_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant receivedAt;
}
