package com.korur.oba.apps.kazan.agenttokenexpiry.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agenttokenexpiry.entity.AgentTokenExpiryAlert;

/**
 * Repository interface for AgentTokenExpiryAlert entity database operations.
 */
@Repository
public interface AgentTokenExpiryAlertRepository extends JpaRepository<AgentTokenExpiryAlert, UUID> {

    /**
     * Records that a token's end is being alerted on, unless it already was. A concurrent insert
     * of the same token waits for the other transaction and then records nothing, so two
     * instances never alert on one token.
     *
     * @param apiTokenId     the token that ends soon
     * @param organizationId the organization the token acts in
     * @return 1 when the token was recorded now, 0 when it was recorded before
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.agent_token_expiry_alerts
                (id, api_token_id, organization_id, created_at, updated_at)
            VALUES (gen_random_uuid(), :apiTokenId, :organizationId, now(), now())
            ON CONFLICT ON CONSTRAINT agent_token_expiry_alerts_api_token_id_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("apiTokenId") UUID apiTokenId,
                       @Param("organizationId") UUID organizationId);
}
