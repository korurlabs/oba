package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * The one SQL rule for which Macs still need a login profile, shared by the list of a run and the check of a
 * single Mac, so the two can never disagree.
 *
 * Bigger picture:
 * A profile carries a single-use token, so the rule sends one only to a Mac that can use it now and never sends
 * a Mac a second one while the first still serves it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public final class DeviceLoginProfileQueryConstant {

    private DeviceLoginProfileQueryConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Lists every live, ENROLLED Mac with an ACTIVE enrollment whose organization has login settings and which
    // has the login app, unless it was sent a profile that still serves it. A Mac that is not ENROLLED takes no
    // commands, so a token sent to it would only expire unused.
    //
    // The Mac must report the app first, because the profile starts a registration that only the app can finish.
    // An app list from before the Mac was last set up does not count.
    // renewal_chain pairs each ACTIVE enrollment with those it renews, so a renewed identity keeps its apps and
    // profile, while a wiped Mac starts without them.
    //
    // A profile serves the Mac while it was built from the current settings, unless it failed before :retryBefore
    // or its token expired before the Mac answered. An expired one is replaced only once the Mac is seen again,
    // so an offline Mac does not collect a new profile every day. A Mac asked for after :requestedAfter is left
    // alone in every case.
    public static final String MISSING_LOGIN_PROFILES = """
            WITH RECURSIVE renewal_chain AS (
                SELECT a.id AS active_enrollment_id, a.id AS enrollment_id, a.renews_enrollment_id
                FROM shrine.device_enrollments a
                WHERE a.status = 'ACTIVE'
                UNION
                SELECT rc.active_enrollment_id, r.id, r.renews_enrollment_id
                FROM shrine.device_enrollments r
                JOIN renewal_chain rc ON r.id = rc.renews_enrollment_id
            )
            SELECT e.organization_id AS organizationId, e.device_id AS deviceId, d.serial_number AS serialNumber,
                   d.udid AS hardwareUuid, s.issuer AS issuer, s.team_id AS teamId
            FROM shrine.device_enrollments e
            JOIN shrine.device_login_settings s ON s.organization_id = e.organization_id
            JOIN shrine.devices d ON d.id = e.device_id AND d.organization_id = e.organization_id
            WHERE e.status = 'ACTIVE'
              AND d.deleted = false
              AND d.status = 'ENROLLED'
              AND d.udid IS NOT NULL
              AND EXISTS (
                  SELECT 1 FROM shrine.device_installed_apps app
                  WHERE app.device_id = e.device_id AND app.organization_id = e.organization_id
                    AND lower(app.bundle_id) = :appIdentifier
                    AND app.collected_at > (
                        SELECT min(first.enrolled_at)
                        FROM renewal_chain rc
                        JOIN shrine.device_enrollments first ON first.id = rc.enrollment_id
                        WHERE rc.active_enrollment_id = e.id
                    )
              )
              AND NOT EXISTS (
                  SELECT 1 FROM shrine.device_login_profiles asked
                  WHERE asked.device_id = e.device_id AND asked.requested_at > :requestedAfter
              )
              AND NOT EXISTS (
                  SELECT 1
                  FROM shrine.device_login_profiles sent
                  JOIN shrine.device_commands c ON c.id = sent.last_command_id
                  JOIN renewal_chain rc ON rc.enrollment_id = c.enrollment_id AND rc.active_enrollment_id = e.id
                  WHERE sent.device_id = e.device_id
                    AND sent.issuer = s.issuer AND sent.team_id = s.team_id
                    AND NOT (
                        c.status IN ('ERROR', 'COMMAND_FORMAT_ERROR', 'CANCELED', 'EXPIRED')
                        AND c.completed_at < :retryBefore
                    )
                    AND NOT (
                        COALESCE(c.completed_at, 'infinity'::timestamptz) > sent.token_expires_at
                        AND COALESCE(d.last_check_in_at > sent.token_expires_at, false)
                    )
              )
            """;
}
