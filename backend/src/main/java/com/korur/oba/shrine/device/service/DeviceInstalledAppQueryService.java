package com.korur.oba.shrine.device.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceInstalledAppEntry;
import com.korur.oba.shrine.device.dto.request.DeviceInstalledAppQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceInstalledAppResponse;

/**
 * Purpose:
 * Read side of the apps installed on an organization's Macs, as their latest InstalledApplicationList
 * answers listed them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 * @see com.korur.oba.shrine.device.service.impl.DeviceInstalledAppQueryServiceImpl
 */
public interface DeviceInstalledAppQueryService {

    /**
     * Purpose:
     * Lists one page of the apps a device of the organization listed in its latest answer.
     *
     * Bigger picture:
     * A device of another organization answers like a missing one, so its id reveals nothing. A Mac that
     * has not answered yet has an empty list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @param request        the paging and sort
     * @return the page of apps
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    Page<DeviceInstalledAppResponse> listInstalledApps(UUID organizationId, UUID deviceId,
            DeviceInstalledAppQueryRequest request);

    /**
     * Purpose:
     * Lists the apps with one of the given bundle ids on every enrolled, not deleted Mac of the organization, with
     * their versions.
     *
     * Bigger picture:
     * Kazan's device check matches these versions against the CVE feed for all Macs at once, so this is one query
     * for the organization, never one per Mac. No bundle id asks for nothing and reads nothing. A retired or
     * unenrolled Mac keeps its last listed apps on record, but they are left out, like the Macs of
     * {@link DeviceQueryService#listEnrolledDevices}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization whose Macs are read
     * @param bundleIds      the bundle ids asked for, such as com.google.Chrome; may be empty
     * @return one entry per listed app with such a bundle id, in no particular order
     */
    List<DeviceInstalledAppEntry> listInstalledAppVersions(UUID organizationId, Set<String> bundleIds);

    /**
     * Purpose:
     * Lists the enrolled, not deleted Macs of the organization that have listed their installed apps at least once.
     *
     * Bigger picture:
     * A Mac that never answered has no apps on record, which says nothing about its versions; Kazan leaves such a
     * Mac unjudged instead of passing it. A retired or unenrolled Mac is left out, as in
     * {@link #listInstalledAppVersions}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization whose Macs are read
     * @return the device IDs of those Macs
     */
    Set<UUID> listDevicesWithInstalledApps(UUID organizationId);
}
