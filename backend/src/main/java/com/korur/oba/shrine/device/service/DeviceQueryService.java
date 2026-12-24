package com.korur.oba.shrine.device.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceAssetEntry;
import com.korur.oba.shrine.device.dto.DevicePostureEntry;
import com.korur.oba.shrine.device.dto.request.DeviceQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceDetailResponse;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;

/**
 * Purpose:
 * Read side of an organization's managed Macs.
 *
 * Bigger picture:
 * Every read is scoped by the organization of the request, so another organization's Macs never show.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceQueryServiceImpl
 */
public interface DeviceQueryService {

    /**
     * Purpose:
     * Lists one page of the organization's live Macs that match the filters, in the requested order.
     *
     * Bigger picture:
     * The owners, the SecurityInfo answers and the escrowed keys of the page are each read in one lookup, so a
     * page costs the same number of queries however many Macs it shows. Each row flags a Mac whose FileVault
     * is on while Ulak holds no recovery key for it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @param request        the paging, filters and sort
     * @return the page of devices
     */
    Page<DeviceListResponse> listDevices(UUID organizationId, DeviceQueryRequest request);

    /**
     * Purpose:
     * Reads one live Mac of the organization with its owner and active enrollment, flagged when its
     * FileVault is on while Ulak holds no recovery key for it.
     *
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return the device
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    DeviceDetailResponse getDevice(UUID organizationId, UUID deviceId);

    /**
     * Purpose:
     * Lists every enrolled Mac of the organization with its serial, name, model and owner.
     *
     * Bigger picture:
     * The compliance inventory keeps each managed Mac as a hardware asset; a Mac that is pending,
     * unenrolled or deleted is left out, so its asset shows as missing there.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @return the enrolled Macs, ordered by serial number
     */
    List<DeviceAssetEntry> listEnrolledDevices(UUID organizationId);

    /**
     * Purpose:
     * Lists every enrolled Mac of the organization with what the device rules check: its macOS version, its last
     * check-in, the protection state of its last SecurityInfo answer and whether Ulak holds its current FileVault
     * recovery key.
     *
     * Bigger picture:
     * The compliance domain checks each managed Mac after every discovery sync and never reads the device tables
     * itself. A value the Mac has not reported is null, so the rule that needs it cannot pass.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     * @param organizationId the organization
     * @return the enrolled Macs, ordered by serial number
     */
    List<DevicePostureEntry> listPostureDevices(UUID organizationId);

    /**
     * Purpose:
     * Tells whether the organization has ever had a device, deleted ones included.
     *
     * Bigger picture:
     * The compliance inventory syncs Macs for such an organization, so a Mac that left management
     * still reaches its asset as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @return true when the organization ever had a device
     */
    boolean hasEverHadDevices(UUID organizationId);

    /**
     * Purpose:
     * Lists every organization that has ever had a device, deleted ones included.
     *
     * Bigger picture:
     * The daily compliance sync of Macs runs for exactly these organizations.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the organization IDs, each once
     */
    List<UUID> listOrganizationIdsThatEverHadDevices();
}
