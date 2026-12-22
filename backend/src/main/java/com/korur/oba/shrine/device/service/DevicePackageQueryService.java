package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;

/**
 * Purpose:
 * Read side of the device packages: which Macs still need a package.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DevicePackageQueryServiceImpl
 */
public interface DevicePackageQueryService {

    /**
     * Purpose:
     * Lists, across every organization that registered the app's package, the enrolled Macs never sent its
     * current file, oldest enrollment first.
     *
     * Bigger picture:
     * A Mac whose install command still waits, or whose install failed, is not listed again, however often
     * its identity renews since; a Mac that enrolled again after a wipe is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param identifier the bundle identifier of the package's app
     * @param limit      the most Macs to return
     * @return the Macs with the package each still needs
     */
    List<DevicePackageTargetProjection> listMacsMissingPackage(String identifier, int limit);
}
