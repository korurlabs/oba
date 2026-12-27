package com.korur.oba.apps.kaya.duty.constant;

/**
 * Purpose:
 * Holds the limits of the duty domain, equal to the column lengths of kaya.duties.
 *
 * Bigger picture:
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public final class DutyConstant {

    private DutyConstant() {
    }

    public static final int NAME_MAX_LENGTH = 120;
    public static final int GOAL_MAX_LENGTH = 4000;
    public static final int WORKFLOW_NAME_MAX_LENGTH = 64;
}
