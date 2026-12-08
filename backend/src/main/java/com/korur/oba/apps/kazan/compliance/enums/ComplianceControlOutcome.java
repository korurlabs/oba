package com.korur.oba.apps.kazan.compliance.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.OptionalDouble;

/**
 * Purpose:
 * Names the answer of a control's last check: whether it passed, failed or cannot
 * be judged.
 *
 * Bigger picture:
 * The only control value besides weight and category that feeds the compliance
 * score; {@link #scoreFactor} says how much each answer counts. It also drives the
 * status of the requirements a control is linked to.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
public enum ComplianceControlOutcome {

    // The control has not been performed yet.
    TODO,

    // The control passed.
    PASS,

    // The control passed in part: some of its conditions are met.
    PARTIAL,

    // The control failed.
    FAIL,

    // The control cannot be assessed because a license or subscription is missing.
    NO_LICENSE,

    // The control does not apply to the organization.
    NOT_APPLICABLE;

    /**
     * Purpose:
     * Gives the contribution factor of this outcome to a compliance score, from 0 to 1,
     * or empty when the outcome is left out of both the achieved and the possible weight.
     *
     * Bigger picture:
     * {@link #PASS} gives 1.0 and {@link #PARTIAL} 0.5. {@link #FAIL} and {@link #TODO}
     * give 0.0, so failing and pending controls lower the score. {@link #NO_LICENSE} and
     * {@link #NOT_APPLICABLE} are not scored, so a control the organization cannot check
     * does not pull its score down.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @return the contribution factor, or empty when the outcome is not scorable
     */
    public OptionalDouble scoreFactor() {
        return switch (this) {
            case PASS -> OptionalDouble.of(1.0);
            case PARTIAL -> OptionalDouble.of(0.5);
            case FAIL, TODO -> OptionalDouble.of(0.0);
            case NO_LICENSE, NOT_APPLICABLE -> OptionalDouble.empty();
        };
    }
}
