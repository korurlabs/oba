package com.korur.oba.apps.kazan.agenttokenexpiry.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity recording that oba raised the incident that an agent's API token ends soon: the agent's
 * own token or the Skills machine token whose user is the agent.
 *
 * The token is unique, so one token raises one incident however many daily runs or instances see
 * it, also after its ticket was closed. The row is written in the transaction that opens the
 * incident ticket, so a report that failed leaves no row and is tried again on the next run.
 */
@Entity
@Table(name = "agent_token_expiry_alerts", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AgentTokenExpiryAlert extends BaseEntity {

    // -------------Atts-----------//

    /**
     * The token the incident is about.
     */
    @Column(name = "api_token_id", nullable = false, updatable = false, unique = true)
    private UUID apiTokenId;

    /**
     * Organization the token acts in, whose board receives the incident.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;
}
