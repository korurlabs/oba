package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.collector.ComplianceDiscoveryCollectorLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveredResource;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceAssetEntry;
import com.korur.oba.shrine.device.service.DeviceQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Finds the Macs Ulak manages for an organization, for the discovery sync of
 * {@link ComplianceAssetSource#ULAK}.
 *
 * Bigger picture:
 * Every enrolled Mac becomes a hardware find whose external id is its serial number, so a renamed
 * or reinstalled Mac keeps its asset, and whose owner is the person assigned to the Mac while that person
 * is an active member. ISO/IEC 27001 A.5.9 lets only such a member answer for an asset, and a Mac keeps
 * its assigned user after the membership ends, so a departed member is never named; an owner a reviewer
 * set in Kazan then stays. A Mac that
 * leaves management (unenrolled or deleted) is no longer listed, so its asset shows as missing
 * until a reviewer retires it. Devices are read only through the device domain's query service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class UlakDeviceDiscoveryCollector implements ComplianceDiscoveryCollector {

    // Tags every log line of this collector with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakDeviceDiscoveryCollector.class);

    // Reads the organization's managed Macs; the device domain stays their only writer.
    private final DeviceQueryService deviceQueryService;

    // Tells which assigned users are still active people of the organization.
    private final OrganizationMemberQueryService organizationMemberQueryService;

    // Records the size of each run.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Names the source this collector reads.
     *
     * Bigger picture:
     * The sync picks the collector of a source by this value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return {@link ComplianceAssetSource#ULAK}
     */
    @Override
    public ComplianceAssetSource source() {
        return ComplianceAssetSource.ULAK;
    }

    /**
     * Purpose:
     * Tells whether the organization has ever had a Mac in Ulak.
     *
     * Bigger picture:
     * A deleted Mac counts, so an organization whose last Mac left management still syncs and sees
     * that Mac's asset as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @return true when the organization ever had a device
     */
    @Override
    public boolean isAvailable(UUID organizationId) {
        return deviceQueryService.hasEverHadDevices(organizationId);
    }

    /**
     * Purpose:
     * Lists every organization that has ever had a Mac in Ulak.
     *
     * Bigger picture:
     * The daily job syncs Macs for exactly these organizations.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the organization IDs, each once
     */
    @Override
    public List<UUID> listAvailableOrganizationIds() {
        return deviceQueryService.listOrganizationIdsThatEverHadDevices();
    }

    /**
     * Purpose:
     * Reads every enrolled Mac of the organization as a hardware find.
     *
     * Bigger picture:
     * The device domain answers in one read, so the result is complete or the call throws.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization, for which {@link #isAvailable} is true
     * @return one find per enrolled Mac
     */
    @Override
    public ComplianceDiscoveryResult collect(UUID organizationId) {
        // Read the Macs under management through the device domain.
        List<DeviceAssetEntry> enrolledMacs = deviceQueryService.listEnrolledDevices(organizationId);
        // Read the organization's active people once for all Macs; only they may own an asset.
        Set<UUID> activePeople = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                EnumSet.allOf(OrganizationMemberRole.class));
        // Describe each Mac as a find with its owner.
        List<ComplianceDiscoveredResource> finds = describeTheMacs(enrolledMacs, activePeople);
        // Record how much the run found, to explain a sync that adds less than expected.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceDiscoveryCollectorLogConstant.ULAK_COLLECTED,
                finds.size(), organizationId);
        return new ComplianceDiscoveryResult(ComplianceAssetSource.ULAK, List.copyOf(finds));
    }

    /**
     * Purpose:
     * Describes each Mac as a find: serial as external id, its name, its model as detail, its owner.
     *
     * Bigger picture:
     * A Mac that has not reported a name yet is named by its serial, so every find has a name a
     * reviewer can recognise. A Mac whose assigned user is no active person of the organization names
     * no owner, so the sync never makes a departed member accountable for it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrolledMacs the Macs under management
     * @param activePeople the user IDs of the organization's active people
     * @return one find per Mac, in the same order
     */
    private static List<ComplianceDiscoveredResource> describeTheMacs(List<DeviceAssetEntry> enrolledMacs,
                                                                      Set<UUID> activePeople) {
        List<ComplianceDiscoveredResource> finds = new ArrayList<>();
        // Look at every Mac under management.
        for (DeviceAssetEntry mac : enrolledMacs) {
            String macName = mac.name();
            // A Mac without a reported name is known by its serial.
            if (macName == null || macName.isBlank()) {
                macName = mac.serialNumber();
            }
            UUID owner = null;
            // Only an active person of the organization owns the Mac's asset.
            if (mac.ownerUserId() != null && activePeople.contains(mac.ownerUserId())) {
                owner = mac.ownerUserId();
            }
            finds.add(new ComplianceDiscoveredResource(ComplianceAssetResourceType.ULAK_DEVICE, mac.serialNumber(),
                    macName, null, null, null, Map.of(), mac.model(), owner));
        }
        return finds;
    }
}
