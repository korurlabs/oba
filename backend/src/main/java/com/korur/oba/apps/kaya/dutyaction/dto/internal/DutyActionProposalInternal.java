package com.korur.oba.apps.kaya.dutyaction.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal

/**
 * Purpose:
 * Carries the parts of a new proposed action together, exactly as the agent sent them.
 *
 * Bigger picture:
 * Nothing is checked here: any part can be missing, too long or not storable, and the kind can be one that is not in
 * {@link com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind}.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 * @param kind        the name of the kind of action
 * @param values      what the action applies to and with which settings, as a text for each name
 * @param reason      why the agent proposes the action
 * @param expectation what the agent expects the action to bring about
 */
public record DutyActionProposalInternal(String kind, Map<String, String> values, String reason, String expectation) {

    /**
     * Purpose:
     * Names the type only, without any part of the proposal.
     *
     * Bigger picture:
     * What an agent sends may repeat what a customer wrote, so it stays out of every log line that prints this record.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "DutyActionProposalInternal";
    }
}
