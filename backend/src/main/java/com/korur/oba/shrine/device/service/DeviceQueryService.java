package com.korur.oba.shrine.device.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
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
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceQueryServiceImpl
 */
public interface DeviceQueryService {

    /**
     * Purpose:
     * Lists one page of the organization's live Macs that match the filters, in the requested order.
     *
     * Bigger picture:
     * The owners of the page are read in one lookup, so a page costs the same number of queries however
     * many owners it shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param request        the paging, filters and sort
     * @return the page of devices
     */
    Page<DeviceListResponse> listDevices(UUID organizationId, DeviceQueryRequest request);

    /**
     * Purpose:
     * Reads one live Mac of the organization with its owner and active enrollment.
     *
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return the device
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    DeviceDetailResponse getDevice(UUID organizationId, UUID deviceId);
}
