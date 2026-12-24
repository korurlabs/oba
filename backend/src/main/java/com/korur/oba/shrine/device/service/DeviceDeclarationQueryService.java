package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;

/**
 * Purpose:
 * Reads an organization's declarations of declarative device management and answers a Mac's
 * DeclarativeManagement check-in.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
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

    /**
     * Purpose:
     * Builds the JSON body Apple specifies for the declaration/{class}/{identifier} endpoint of a
     * DeclarativeManagement check-in: the one declaration the Mac asks for.
     *
     * Bigger picture:
     * The caller passes the organization of the verified signer, so a Mac never reads another
     * organization's declaration; the request reader admits only an endpoint of that form.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the verified signer
     * @param endpoint       the endpoint the Mac asked for, declaration/{class}/{identifier}
     * @return the JSON body of the declaration
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_005 when the
     *         organization has no such declaration of that class
     */
    byte[] buildDeclarationAnswer(UUID organizationId, String endpoint);

    /**
     * Purpose:
     * Finds the organization's update enforcement that its Macs apply: the stored enforcement, only while the
     * stored activation names it.
     *
     * Bigger picture:
     * A Mac applies only the configurations an activation names, and a baseline save that finds no Apple release
     * for the required version leaves the old enforcement row stored but out of the activation. The device list
     * and detail both read the enforcement here, so neither shows a version or deadline a Mac no longer applies.
     * The reads are scoped by the organization, so another organization's declarations read as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization
     * @return the enforcement, empty when the organization has none or its activation does not name it
     */
    Optional<DeviceDeclaration> findAppliedUpdateEnforcement(UUID organizationId);
}
