package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;

/**
 * Purpose:
 * Reads an organization's declarations of declarative device management.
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
}
