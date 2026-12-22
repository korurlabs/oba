package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Stores the declarations that make every Mac of an organization install the required macOS version by its
 * deadline and report its update state.
 *
 * Bigger picture:
 * The target version is Apple's latest security release within the major version of the effective baseline's
 * minimum macOS version (minimum 14.0 gives the latest 14.x), read from the stored Apple security releases; the
 * minimum itself is never pushed. The deadline days come from the effective baseline: the organization's own
 * row, or the defaults when it never set one. Telling the Macs is left to the caller, which queues
 * DeclarativeManagement when a declaration changed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceUpdateDeclarationServiceImpl
 */
public interface DeviceUpdateDeclarationService {

    /**
     * Purpose:
     * Builds the software update enforcement, its status subscriptions and the activation that applies both,
     * and stores each under its fixed identifier, with a new server token when its content changed.
     *
     * Bigger picture:
     * Joins the caller's transaction. The enforcement targets Apple's latest security release of the baseline
     * minimum's major version. While no release of that major version is stored, no enforcement is saved and
     * the activation names only the status subscriptions, so no version is guessed. The deadline is the
     * baseline's update deadline days from the day the target version was first saved, at the end of that
     * working day on the Mac's own clock: that day stays while the target version stays, so a repeated save
     * keeps every token, a change of only the deadline days moves the deadline and its token, and a newer
     * release starts a new deadline. A caller saving for one organization from parallel requests serialises
     * them itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Macs receive the declarations
     * @return true when at least one of the three declarations is new or changed
     */
    boolean saveUpdateDeclarations(UUID organizationId);
}
