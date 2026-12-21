package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;

/**
 * Purpose:
 * Reads an organization's declarations of declarative device management and answers a Mac's
 * DeclarativeManagement check-in.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @see com.korur.oba.shrine.device.service.impl.DeviceDeclarationQueryServiceImpl
 */
public interface DeviceDeclarationQueryService {

    /**
     * Purpose:
     * Returns the organization's sync tokens.
     *
     * Bigger picture:
     * The declarations token is derived from the identifiers and server tokens of every declaration, so it
     * changes with any of them and never falls out of step with the rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization
     * @return the declarations token and when a declaration last changed
     */
    DeviceSyncTokens getSyncTokens(UUID organizationId);

    /**
     * Purpose:
     * Answers a DeclarativeManagement check-in for the tokens or declaration-items endpoint with the JSON
     * body Apple specifies.
     *
     * Bigger picture:
     * Only a Mac whose enrollment is ACTIVE is answered, and only with its own organization's declarations,
     * taken from the verified signer and never from the message.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param principal the verified signer
     * @param message   the DeclarativeManagement message, with an endpoint Ulak answers
     * @return the JSON body of the TokensResponse or DeclarationItemsResponse
     * @throws com.korur.oba.dojo.exception.internal.auth.UnauthorizedException when the enrollment is
     *         missing, of another device or not ACTIVE
     * @throws com.korur.oba.dojo.exception.internal.business.GoneException DEV_STA_003 for a message of a
     *         user channel
     */
    byte[] answerDeclarativeManagement(UlakDevicePrincipal principal, DeviceCheckInMessage message);
}
