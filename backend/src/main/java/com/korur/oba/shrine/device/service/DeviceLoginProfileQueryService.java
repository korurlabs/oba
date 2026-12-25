package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.device.dto.projection.DeviceAppListTargetProjection;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;

/**
 * Purpose:
 * Read side of the login profiles of the Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 * @see com.korur.oba.shrine.device.service.impl.DeviceLoginProfileQueryServiceImpl
 */
public interface DeviceLoginProfileQueryService {

    /**
     * Purpose:
     * Lists, across every organization with login settings, the Macs that still need a login profile.
     *
     * Bigger picture:
     * A Mac claimed within the request interval is left out, and a Mac whose profile was refused is listed again
     * only after the retry interval, so no Mac is sent tokens in a loop.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param limit the most Macs to return
     * @return the Macs; empty when every Mac has what it needs
     */
    List<DeviceLoginProfileTargetProjection> listMacsMissingLoginProfile(int limit);

    /**
     * Purpose:
     * Lists the Macs that accepted the login app but have not listed it since.
     *
     * Bigger picture:
     * The login profile waits for the Mac to list the app, and Macs list their apps once a day. Asking these
     * Macs now lets a new Mac sign in within minutes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param limit the most Macs to return
     * @return the Macs; empty when no Mac is waiting
     */
    List<DeviceAppListTargetProjection> listMacsToAskForTheirApps(int limit);
}
