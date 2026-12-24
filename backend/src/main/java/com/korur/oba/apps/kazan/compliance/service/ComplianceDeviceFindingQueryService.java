package com.korur.oba.apps.kazan.compliance.service;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;

/**
 * Purpose:
 * Read side of the device findings: the open tickets Kazan holds for the device rules a Mac fails, and the rule
 * outcomes of each Mac's latest check.
 *
 * Bigger picture:
 * Ulak reads a Mac's findings and checks only through this service, never through the ticket or snapshot
 * repository, so the incident key format and the snapshot shape stay a matter of Kazan.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface ComplianceDeviceFindingQueryService {

    /**
     * Purpose:
     * Reads the open device findings of a set of Macs of the organization, in one query.
     *
     * Bigger picture:
     * A finding is open while its ticket is not DONE. The incident key of every rule of every Mac is rebuilt and the
     * open tickets carrying one of those keys are read on all boards of the organization, oldest first, so a ticket
     * of another organization is never returned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the Macs
     * @param serialNumbers  the serial numbers of the Macs
     * @return the open findings of each Mac by serial number; every serial number asked for is present, with an empty
     *         list when the Mac has no open finding
     */
    Map<String, List<ComplianceDeviceFindingInternal>> getOpenFindingsBySerialNumber(UUID organizationId,
                                                                                    Collection<String> serialNumbers);

    /**
     * Purpose:
     * Reads the rule outcomes of the latest posture snapshot of each of the organization's devices, in one query.
     *
     * Bigger picture:
     * Open findings alone never prove a Mac compliant: a Mac never checked has none, an UNKNOWN outcome opens none
     * and a FAIL whose ticket could not be reported has none either. The latest check's outcomes say how the Mac
     * did. A device is keyed by its shrine device id, so a re-enrolled Mac with a new device has no outcomes until
     * its first check. Two latest snapshots with the same check time give the outcomes of both.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the Macs
     * @param deviceIds      the shrine device ids of the Macs
     * @return the outcomes of the latest check of each device that has one; a device never checked is absent
     */
    Map<UUID, List<ComplianceDeviceRuleOutcome>> getLatestRuleOutcomesByDeviceId(UUID organizationId,
                                                                               Collection<UUID> deviceIds);
}
