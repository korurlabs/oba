package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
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
     * Builds the JSON body Apple specifies for the tokens or declaration-items endpoint of a
     * DeclarativeManagement check-in.
     *
     * Bigger picture:
     * The caller has verified the Mac and passes the organization of the verified signer, never one taken
     * from the message, so a Mac only ever sees its own organization's declarations.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the verified signer
     * @param endpoint       the endpoint the Mac asked for, one Ulak answers
     * @return the JSON body of the TokensResponse or DeclarationItemsResponse
     */
    byte[] buildDeclarativeManagementAnswer(UUID organizationId, String endpoint);
}
