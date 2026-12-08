package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreServiceImpl} and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreTrendServiceImpl} write while they lock,
 * recalculate and read the score.
 *
 * Bigger picture:
 * The lines show when a score row was created, what each recalculation produced and
 * how a trend was built, so a wrong score or chart can be explained from the log.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceScoreServiceLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     */
    private ComplianceScoreServiceLogConstant() {
    }

    // Logged after the organization's score row is locked, with whether it had to be inserted first.
    public static final String COMPLIANCE_SCORE_LOCKED = "Compliance score row locked: organizationId={}, inserted={}";

    // Logged after a recalculation, with the new score and whether a history snapshot was written.
    public static final String COMPLIANCE_SCORE_RECALCULATED = "Compliance score recalculated: organizationId={}, event={}, "
            + "scorePercentage={}, scoreLevel={}, snapshotWritten={}";

    // Logged when a trend is asked for an organization that has no score yet, so it is empty.
    public static final String COMPLIANCE_SCORE_TREND_SKIPPED_NOT_SCORED = "Compliance score trend skipped, organization not "
            + "scored yet: organizationId={}";

    // Logged after a trend is built, with its window and number of points.
    public static final String COMPLIANCE_SCORE_TREND_BUILT = "Compliance score trend built: organizationId={}, windowStart={}, "
            + "days={}, points={}";
}
