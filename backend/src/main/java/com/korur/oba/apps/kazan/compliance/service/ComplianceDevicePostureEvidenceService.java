package com.korur.oba.apps.kazan.compliance.service;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;

/**
 * Purpose:
 * Records each check of the organization's Macs as evidence on its DEVICES controls.
 *
 * Bigger picture:
 * Called by the device posture check after every Mac was judged and before the failed rules are reported, so the
 * evidence of a check exists whether or not its tickets can be opened.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public interface ComplianceDevicePostureEvidenceService {

    /**
     * Purpose:
     * Stores one snapshot per checked Mac and one DEVICE_POSTURE evidence item citing it, linked to every DEVICES
     * control of the organization.
     *
     * Bigger picture:
     * Runs in one transaction, so a check is recorded for every Mac or for none. Each evidence item takes the next
     * number of the organization's evidence counter, like evidence a member creates.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Macs were checked
     * @param postures       one posture per checked Mac
     */
    void recordPostures(UUID organizationId, List<ComplianceDevicePostureInternal> postures);
}
