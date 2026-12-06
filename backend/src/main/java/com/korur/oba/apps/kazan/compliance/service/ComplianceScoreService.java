package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;

/**
 * Purpose:
 * Write service of an organization's compliance score row and its snapshots.
 *
 * Bigger picture:
 * A control write that changes the score calls {@link #lockScore(UUID)} before it
 * changes the control and {@link #recalculate(UUID, ComplianceScoreSnapshotEventType, UUID)}
 * after, in the same transaction. Both methods require that transaction: the
 * lock lives until it commits, and a failed score write rolls the control write
 * back. The caller is {@link ComplianceControlService}; the snapshots feed the trend
 * of {@link ComplianceScoreTrendService}. Implemented by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
public interface ComplianceScoreService {

    /**
     * Purpose:
     * Creates the organization's score row when it has none and locks it until
     * the transaction ends.
     *
     * Bigger picture:
     * The lock makes the scoring writes of one organization run one after another,
     * so two admins changing controls at the same moment cannot leave a stored score
     * that matches neither change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     */
    void lockScore(UUID organizationId);

    /**
     * Purpose:
     * Scores all controls of the organization and stores the result on the locked
     * row with the calculation time.
     *
     * Bigger picture:
     * The formula is {@link ComplianceScoreCalculateService#calculate}. A snapshot is
     * appended only when the percentage or the level differs from the stored one, so
     * the trend chart gets one point per real change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param eventType      the control change that caused the recalculation
     * @param performedById  the user who made the change, or null for a system change
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException
     *         when {@link #lockScore(UUID)} was not called first in the transaction
     */
    void recalculate(UUID organizationId, ComplianceScoreSnapshotEventType eventType, UUID performedById);
}
