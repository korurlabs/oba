package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;

/**
 * Purpose:
 * Handles the check-in messages of a managed Mac: Authenticate, TokenUpdate and CheckOut, which move its
 * enrollment through PENDING, AUTHENTICATED, ACTIVE and INACTIVE.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceCheckInServiceImpl
 */
public interface DeviceCheckInService {

    /**
     * Purpose:
     * Applies one check-in message of the Mac whose identity signed it.
     *
     * Bigger picture:
     * Runs in one transaction that first locks the device row and then re-reads the signer's
     * enrollment, so no two transitions of one Mac interleave and a message never acts on a state the
     * signature check saw but that changed since. A message the state machine does not allow changes
     * nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified signer: organization, connection, device and enrollment
     * @param message   the message read from the body
     * @throws com.korur.oba.dojo.exception.internal.auth.UnauthorizedException when the enrollment's
     *         state, the attested identity or the push topic does not allow the message
     * @throws com.korur.oba.dojo.exception.internal.business.GoneException DEV_STA_003 for a message of a
     *         user channel
     */
    void checkIn(UlakDevicePrincipal principal, DeviceCheckInMessage message);
}
