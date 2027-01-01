package com.korur.oba.apps.kaya.dutyaction.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;

/**
 * Purpose:
 * One proposed action of a duty that was refused or that expired without a verdict, a row of
 * {@link com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository#findLatestUnapprovedActions}.
 *
 * Bigger picture:
 * The values and the reasons are texts that an agent wrote. Never log this object: its description may print them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
public interface UnapprovedDutyActionProjection {

    /**
     * @return the ID of the proposal
     */
    UUID getProposalId();

    /**
     * @return the time of the proposal
     */
    Instant getProposedAt();

    /**
     * @return the kind of action
     */
    DutyActionKind getKind();

    /**
     * @return the values of the action by name, as they are stored
     */
    Map<String, String> getActionValues();

    /**
     * @return why the agent proposed the action
     */
    String getReason();

    /**
     * @return why the reviewer refused the action; null for an expired action
     */
    String getRefusalReason();

    /**
     * @return when the reviewer refused the action; null for an expired action
     */
    Instant getDecidedAt();
}
