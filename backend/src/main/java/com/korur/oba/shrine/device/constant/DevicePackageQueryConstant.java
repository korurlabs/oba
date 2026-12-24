package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * The one SQL rule for which required apps a Mac still misses, shared by the rollout's list and its check of
 * a single Mac, so the two can never disagree.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class DevicePackageQueryConstant {

    private DevicePackageQueryConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Landed version rule, on app list row "app" and package "p": the listed version has landed when it equals
    // the registered one, or when both are purely numeric dot-separated versions and the listed one is the same
    // or newer, compared segment by segment as integers, so an app that updates itself (Cloudflare WARP does)
    // is not downgraded. Other versions are free text and count only when equal. The cast sits inside CASE as
    // PostgreSQL does not promise to evaluate AND from left to right; 9 digits per segment keep it inside int.
    // The list holds the short version the Mac reports (CFBundleShortVersionString), or the build version when
    // the app has none, so the registered version must be the same kind: a higher one, such as a build number,
    // sends the file again after every retry interval, and a lower one counts any listed version as landed.
    private static final String LANDED_VERSION_RULE = """
            (app.version = p.bundle_version
                OR CASE
                    WHEN app.version ~ '^[0-9]{1,9}([.][0-9]{1,9})*$'
                        AND p.bundle_version ~ '^[0-9]{1,9}([.][0-9]{1,9})*$'
                    THEN CAST(string_to_array(app.version, '.') AS int[])
                        >= CAST(string_to_array(p.bundle_version, '.') AS int[])
                    ELSE false
                END)
            """;

    // Pairs every ENROLLED, not deleted Mac with an ACTIVE enrollment with each app its organization requires,
    // unless its app list already shows the app landed or the Mac was sent the app's current file and nothing
    // shows that it is missing. A command that still waits for its answer counts as sent, so a Mac never gets
    // a second install of one file while one is pending.
    //
    // One query reads every organization in one pass. Each lookup inside it uses an existing index: the
    // install's (device_id, package_id) key, the command's primary key, the app list's (device_id,
    // organization_id), and the primary key of device_enrollments for each step back along the renewal chain,
    // so no new index is needed.
    //
    // Sent counts only for a command of the ACTIVE enrollment or of an enrollment it renews, however many
    // renewals back: a renewal keeps the Mac's apps, but a wiped Mac enrolls anew and starts without them.
    // renewal_chain pairs each ACTIVE enrollment with those enrollments. For the same reason only an app list
    // collected since one of them began can show the app landed. That check needs no install row, so a Mac
    // that already runs the app, or a newer version, is not sent the file when the app is first required or a
    // new file is registered.
    //
    // A command answered before :retryBefore no longer counts when it failed, or when the Mac acknowledged it
    // and a later app list does not show the app landed. A Mac acknowledges before the download and install
    // finish, so only a list collected more than :landingGraceSeconds after the answer is later. A Mac without
    // a later list keeps the benefit of the doubt, so an offline Mac is not sent the package again and again.
    public static final String MISSING_REQUIRED_APPS = """
            WITH RECURSIVE renewal_chain AS (
                SELECT a.id AS active_enrollment_id, a.id AS enrollment_id, a.renews_enrollment_id
                FROM shrine.device_enrollments a
                WHERE a.status = 'ACTIVE'
                UNION
                SELECT rc.active_enrollment_id, r.id, r.renews_enrollment_id
                FROM shrine.device_enrollments r
                JOIN renewal_chain rc ON r.id = rc.renews_enrollment_id
            )
            SELECT e.organization_id AS organizationId, e.device_id AS deviceId, p.id AS packageId
            FROM shrine.device_enrollments e
            JOIN shrine.device_packages p ON p.organization_id = e.organization_id AND p.required
            JOIN shrine.devices d ON d.id = e.device_id AND d.organization_id = e.organization_id
            WHERE e.status = 'ACTIVE'
              AND d.deleted = false
              AND d.status = 'ENROLLED'
              AND NOT EXISTS (
                  SELECT 1
                  FROM shrine.device_installed_apps app
                  JOIN renewal_chain rc ON rc.active_enrollment_id = e.id
                  JOIN shrine.device_enrollments listed_under ON listed_under.id = rc.enrollment_id
                  WHERE app.device_id = e.device_id AND app.organization_id = e.organization_id
                    AND app.collected_at >= listed_under.enrolled_at
                    AND lower(app.bundle_id) = lower(p.identifier)
                    AND """ + LANDED_VERSION_RULE + """
              )
              AND NOT EXISTS (
                  SELECT 1
                  FROM shrine.device_package_installs i
                  JOIN shrine.device_commands c ON c.id = i.last_command_id
                  JOIN renewal_chain rc ON rc.enrollment_id = c.enrollment_id AND rc.active_enrollment_id = e.id
                  WHERE i.device_id = e.device_id AND i.package_id = p.id
                    AND i.organization_id = e.organization_id AND i.package_sha256 = p.package_sha256
                    AND NOT (
                        c.completed_at IS NOT NULL AND c.completed_at < :retryBefore
                        AND (
                            c.status IN ('ERROR', 'COMMAND_FORMAT_ERROR', 'CANCELED', 'EXPIRED')
                            OR (
                                c.status = 'ACKNOWLEDGED'
                                AND EXISTS (
                                    SELECT 1 FROM shrine.device_installed_apps listed
                                    WHERE listed.device_id = i.device_id
                                      AND listed.organization_id = i.organization_id
                                      AND listed.collected_at > c.completed_at
                                          + make_interval(secs => CAST(:landingGraceSeconds AS double precision))
                                )
                                AND NOT EXISTS (
                                    SELECT 1 FROM shrine.device_installed_apps app
                                    WHERE app.device_id = i.device_id
                                      AND app.organization_id = i.organization_id
                                      AND lower(app.bundle_id) = lower(p.identifier)
                                      AND """ + LANDED_VERSION_RULE + """
                                )
                            )
                        )
                    )
              )
            """;
}
