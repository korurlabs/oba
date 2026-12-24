package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.request.DevicePostureCheckRequest;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse;

/**
 * Purpose:
 * Scores the devices Cloudflare's custom device posture integration asks about, from Kazan's verdict on each Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface DevicePostureQueryService {

    /**
     * Purpose:
     * Gives each device Cloudflare listed a score, matching it to a Mac of the organization by serial number.
     *
     * Bigger picture:
     * A Mac passes (100) only when it is ENROLLED, Kazan has checked it, every rule of its latest check passed and it
     * holds no open finding. Every other device fails (0): a FAIL or an UNKNOWN in the latest check (even when no
     * ticket was opened for it), a Mac with open findings, an enrolled Mac Kazan has never checked, a Mac that is
     * pending or unenrolled, and a serial number the organization does not have, which also gets an empty Ulak
     * device ID. Access control fails closed. Only the organization's own live Macs and their own checks count, so a
     * Mac of another organization never scores. A device id listed more than once gets one score, which passes only
     * when every listing passes. The Macs, their findings and their latest checks are read in one query each.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the Cloudflare connection the request was signed for
     * @param request        the devices Cloudflare listed
     * @return the score of every listed device, by Cloudflare's device id
     */
    DevicePostureCheckResponse checkDevices(UUID organizationId, DevicePostureCheckRequest request);
}
