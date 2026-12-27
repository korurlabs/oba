package com.korur.oba.apps.kaya.duty.enums;

/**
 * Purpose:
 * States how often a schedule of a duty repeats. Mapped by name to kaya_duty_schedule_type_enum in PostgreSQL, in its
 * order.
 *
 * Bigger picture:
 * The type decides which day field a schedule has, and check constraints refuse any other combination.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public enum DutyScheduleType {

    // Every day; has no day field.
    DAILY,

    // Once a week, on its weekday.
    WEEKLY,

    // Once a month, on its day of the month.
    MONTHLY
}
