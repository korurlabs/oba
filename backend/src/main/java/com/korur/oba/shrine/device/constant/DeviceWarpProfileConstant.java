package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Keys and values of the profile that enrolls the Cloudflare WARP client of a Mac in its organization's Zero
 * Trust team, as Cloudflare's managed deployment parameters name them.
 *
 * Bigger picture:
 * The profile carries the team name only, never a service token: each person enrolls the client with their
 * own login.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class DeviceWarpProfileConstant {

    private DeviceWarpProfileConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Profile ─────────────────────────────────────────────────────────────
    // Fixed PayloadIdentifier: a changed team replaces the WARP settings already installed on a Mac.
    public static final String WARP_PROFILE_IDENTIFIER = "com.korur.ulak.warp";
    public static final String WARP_PROFILE_DISPLAY_NAME = "Ulak Cloudflare WARP";
    public static final String WARP_PROFILE_DESCRIPTION = "Enrolls the Cloudflare WARP client in your "
            + "organization's Zero Trust team; you sign in with your own account.";
    public static final String WARP_PAYLOAD_TYPE = "com.cloudflare.warp";
    public static final String WARP_PAYLOAD_IDENTIFIER = "com.korur.ulak.warp.settings";
    public static final String WARP_PAYLOAD_DISPLAY_NAME = "Cloudflare WARP";

    // ── Parameters ──────────────────────────────────────────────────────────
    // The Zero Trust team name the client registers with.
    public static final String KEY_ORGANIZATION = "organization";
    // Minutes after which the client turns itself back on when the person switched it off.
    public static final String KEY_AUTO_CONNECT = "auto_connect";
    // Cloudflare recommends a very low value, so a Mac is never off the organization's network rules for long.
    public static final int AUTO_CONNECT_MINUTES = 1;
    // The privacy screens of the first launch are hidden; the organization already informs its people.
    public static final String KEY_ONBOARDING = "onboarding";
    // The person may still pause the client, for example on a captive portal; auto_connect turns it back on.
    public static final String KEY_SWITCH_LOCKED = "switch_locked";
    // Traffic and DNS go through Cloudflare, the mode the organization's Gateway rules need.
    public static final String KEY_SERVICE_MODE = "service_mode";
    public static final String SERVICE_MODE_WARP = "warp";

    // ── Lock ────────────────────────────────────────────────────────────────
    // One advisory lock per organization and profile, so two Macs answering at once never save the profile twice.
    public static final String PROFILE_LOCK_KEY_FORMAT = "ulak-profile:%s:%s";
}
