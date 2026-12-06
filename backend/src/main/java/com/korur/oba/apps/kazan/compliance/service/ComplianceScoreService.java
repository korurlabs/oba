package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;

/**
 * Write service of an organization's compliance score row and its snapshots.
 *
 * A control write that changes the score calls {@link #lockScore(UUID)} before it
 * changes the control and {@link #recalculate(UUID, ComplianceScoreSnapshotEventType, UUID)}
 * after, in the same transaction. Both methods require that transaction: the
 * lock lives until it commits, and a failed score write rolls the control write
 * back.
 */
public interface ComplianceScoreService {

    /**
     * Creates the organization's score row when it has none and locks it until
     * the transaction ends, so the scoring writes of one organization run one
     * after another.
     *
     * @param organizationId the organization of the request
     */
    void lockScore(UUID organizationId);

    /**
     * Scores all controls of the organization, stores the result on the locked
     * row with the calculation time, and appends a snapshot when the
     * percentage or the level differs from the stored one.
     *
     * @param organizationId the organization of the request
     * @param eventType      the control change that caused the recalculation
     * @param performedById  the user who made the change, or null for a system change
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException
     *         when {@link #lockScore(UUID)} was not called first in the transaction
     */
    void recalculate(UUID organizationId, ComplianceScoreSnapshotEventType eventType, UUID performedById);
}
