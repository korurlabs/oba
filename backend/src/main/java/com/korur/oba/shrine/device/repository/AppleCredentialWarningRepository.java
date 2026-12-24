package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.AppleCredentialWarning;

/**
 * Purpose:
 * Records the warnings emailed about the ending credentials of the Apple connections.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface AppleCredentialWarningRepository extends JpaRepository<AppleCredentialWarning, UUID>,
        JpaSpecificationExecutor<AppleCredentialWarning> {

    /**
     * Purpose:
     * Records a warning unless it was recorded before.
     *
     * Bigger picture:
     * A concurrent insert of the same warning waits for the other transaction and then records nothing,
     * so two instances running the daily check send the warning once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the connection
     * @param connectionId   the connection
     * @param credential     the credential's name
     * @param notAfter       the end date the warning is about
     * @param thresholdDays  days before the end the warning stands for, 0 once ended
     * @return 1 when the warning was recorded now, 0 when it was recorded before
     */
    @Modifying
    @Query(value = """
            INSERT INTO shrine.apple_credential_warnings
                (id, organization_id, connection_id, credential, not_after, threshold_days, created_at, updated_at)
            VALUES (gen_random_uuid(), :organizationId, :connectionId, :credential, :notAfter, :thresholdDays,
                    now(), now())
            ON CONFLICT ON CONSTRAINT apple_credential_warnings_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("organizationId") UUID organizationId,
                       @Param("connectionId") UUID connectionId,
                       @Param("credential") String credential,
                       @Param("notAfter") Instant notAfter,
                       @Param("thresholdDays") int thresholdDays);
}
