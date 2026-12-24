package com.korur.oba.apps.kazan.compliance.service;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;

/**
 * Purpose:
 * Turns every device rule a Mac fails into an incident ticket on the board Ulak incidents are routed to.
 *
 * Bigger picture:
 * Findings are tickets, not vulnerabilities: nothing creates a vulnerability automatically, and a ticket reaches the
 * people who fix the Mac. A rule that passes or cannot be judged reports nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public interface ComplianceDeviceFindingService {

    /**
     * Purpose:
     * Reports each failed rule of each Mac as a P1 incident with the key ulak-device:{serial}:{rule}.
     *
     * Bigger picture:
     * The key keeps one open ticket per rule and Mac, so a Mac failing daily opens no second ticket. Each report runs
     * in a transaction of its own, never in the caller's, so a refused report (no board takes Ulak incidents, for
     * example) cannot roll back what the caller stored; it is logged at ERROR, and the next finding is still reported.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization of the Macs
     * @param postures       how each Mac did on every device rule
     */
    void reportFailedRules(UUID organizationId, List<ComplianceDevicePostureInternal> postures);

    /**
     * Purpose:
     * Closes the open finding ticket of each rule a Mac passes again.
     *
     * Bigger picture:
     * Only a PASS closes a finding; a rule that cannot be judged says nothing about the Mac, so its ticket stays open.
     * The open tickets of every passed rule are read in one query, and each close runs in a transaction of its own,
     * never in the caller's, so a failed close is logged at ERROR, rolls back only itself and never what the caller
     * stored; the next sync tries it again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the Macs
     * @param postures       how each Mac did on every device rule
     */
    void closePassedRules(UUID organizationId, List<ComplianceDevicePostureInternal> postures);
}
