package com.korur.oba.apps.kazan.compliance.service;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;

/**
 * Purpose:
 * Read side of the device findings: the open tickets Kazan holds for the device rules a Mac fails.
 *
 * Bigger picture:
 * Ulak reads a Mac's findings only through this service, never through the ticket repository, so the incident key
 * format stays a matter of Kazan.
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
}
