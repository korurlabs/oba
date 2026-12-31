package com.korur.oba.apps.skills.agentwork.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Asks to tell the person named for a standing duty that the duty had no run on a day.
 *
 * Bigger picture:
 * It is published in the transaction that finds the day without a run and handled after its commit, so a finding that
 * is rolled back tells nobody and a notice that fails cannot undo it or hold its locks. The notice id names one
 * request, not the duty and its day: the same event handled twice gives one notice, but a second request for the same
 * day gives a second one. The id is random as a precaution, so it does not follow from the duty and the day.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 *
 * @param organizationId the organization of the duty
 * @param noticeId       the one request this event stands for; it gets one notice
 * @param dutyId         the duty that had no run
 * @param agentUserId    the agent of the duty
 * @param day            the calendar day in UTC without a run
 */
public record AgentDutyDayWithoutRunEvent(UUID organizationId, UUID noticeId, UUID dutyId, UUID agentUserId,
                                          LocalDate day) {
}
