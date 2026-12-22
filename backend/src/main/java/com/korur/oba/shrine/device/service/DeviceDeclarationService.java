package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Purpose:
 * Stores the declarations of declarative device management that every managed Mac of an organization
 * receives.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceDeclarationServiceImpl
 */
public interface DeviceDeclarationService {

    /**
     * Purpose:
     * Stores the organization's declaration under its identifier, giving it a new server token when it is new
     * or its type or payload changed.
     *
     * Bigger picture:
     * A new server token changes the organization's declarations token, which tells every Mac to fetch the
     * declaration again; an unchanged declaration keeps its token, so a repeated save sends no Mac back to
     * the server. The caller runs this in its own transaction, beside the commands that tell the Macs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization
     * @param identifier     the declaration's Identifier
     * @param type           the declaration's Type, starting with one of Apple's four declaration classes
     * @param payload        the declaration's Payload dictionary
     * @return true when the declaration is new or changed and got a new server token
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException DEV_VAL_001 when the type
     *                                                                             starts with no known class
     */
    boolean saveDeclaration(UUID organizationId, String identifier, String type, Map<String, Object> payload);

    /**
     * Purpose:
     * Stores the organization's update enforcement like {@link #saveDeclaration(UUID, String, String, Map)},
     * and keeps beside it the day its deadline counts from.
     *
     * Bigger picture:
     * The day is written only with a new or changed declaration and never reaches the Mac. It changes only
     * with the target version, and a new target version changes the payload, so it is always stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId   the organization
     * @param identifier       the declaration's Identifier
     * @param type             the declaration's Type, starting with one of Apple's four declaration classes
     * @param payload          the declaration's Payload dictionary
     * @param deadlineStartDay the day the deadline counts from
     * @return true when the declaration is new or changed and got a new server token
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException DEV_VAL_001 when the type
     *                                                                             starts with no known class
     */
    boolean saveDeclaration(UUID organizationId, String identifier, String type, Map<String, Object> payload,
            LocalDate deadlineStartDay);
}
