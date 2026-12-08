package com.korur.oba.apps.kazan.drill.constant;

/**
 * Purpose:
 * Holds the texts the completion of a drill ticket writes.
 *
 * Bigger picture:
 * The evidence a finished drill ticket records names the ticket in its title, so an auditor who reads the
 * evidence register sees which drill proved the controls. Final with a private constructor, since it only holds
 * constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class DrillConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private DrillConstant() {
    }

    // Title of the evidence a finished drill ticket records: the ticket key, then the ticket title.
    public static final String EVIDENCE_TITLE_FORMAT = "Drill %s: %s";
}
