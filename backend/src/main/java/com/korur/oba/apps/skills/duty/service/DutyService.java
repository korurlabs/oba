package com.korur.oba.apps.skills.duty.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyStartRequest;
import com.korur.oba.apps.skills.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.skills.duty.dto.response.DutyDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Creates, changes, starts and stops the duties of an organization for a person. A stop also ends the open run of the
 * duty. For the server itself it settles the day whose daily start of a duty is done, and the day on which a duty was
 * checked for a day without a run, and it clears the checked days of all duties.
 *
 * Bigger picture:
 * The write side of the duty domain. What it does for a person it refuses to an agent itself, but not to a person with
 * too low a role: the caller must check the role, the app access and the rules on the request fields first.
 * {@link #settleRunDay}, {@link #settleCheckedDay} and {@link #clearCheckedDays} are the exceptions: they take no user
 * and check no access, so no request may reach the first two unchecked, and none may reach the clear at all.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-30
 */
public interface DutyService {

    /**
     * Purpose:
     * Creates a stopped duty in the organization and makes the person who creates it its approver.
     *
     * Bigger picture:
     * The goal tells an agent what to do every day, so whoever creates the duty answers for it. The agent, the named
     * person and the repository are checked in that order, and the first one that cannot be used refuses the duty.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param user           the person who creates the duty and becomes its approver
     * @param organizationId the organization of the request, which will own the duty
     * @param request        what the person chose for the duty
     * @return the created duty with its generated id and times
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when the user is an agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the organization does
     *         not have the repository
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_DTY_003 when the agent is not an
     *         active agent of the organization, SKL_DTY_004 when the named person is not an active person of it,
     *         APP_VAL_002 when either has no access to Skills, SKL_VAL_002 when the repository is archived
     */
    DutyDetailResponse createDuty(User user, UUID organizationId, DutyCreateRequest request);

    /**
     * Purpose:
     * Replaces everything a person may set on a duty and makes that person its approver. The status stays as it is.
     *
     * Bigger picture:
     * The goal tells an agent what to do every day, so whoever changes it answers for it. A new agent, named person or
     * repository must be usable; one that stays is not checked. A save that changes nothing keeps the version.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param user           the person who changes the duty and becomes its approver
     * @param organizationId the organization of the request
     * @param dutyId         the duty id
     * @param request        the full new state, with the version the client read
     * @return the changed duty with its new version
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when the user is an agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_DTY_001 when the organization has
     *         no such duty, SKL_NF_001 when it does not have the new repository
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_DTY_002 when the change is based on
     *         another version than the stored one
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_DTY_003, SKL_DTY_004, APP_VAL_002
     *         or SKL_VAL_002 when the new agent, named person or repository cannot be used
     * @throws org.springframework.dao.OptimisticLockingFailureException when another change was saved after the duty
     *         was read here
     */
    DutyDetailResponse updateDuty(User user, UUID organizationId, UUID dutyId, DutyUpdateRequest request);

    /**
     * Purpose:
     * Makes a duty active, makes the person who starts it its approver and records from which day it is due.
     *
     * Bigger picture:
     * Whoever starts a duty lets its agent work on the goal, so the start is refused when the duty changed after the
     * person read it. The agent, the named person and the repository are checked in that order, because each may have
     * become unusable since they were chosen. Starting an active duty checks none of them and changes nothing: the
     * approver, the first due day and the version stay. Any other duty is due from today in UTC when its start time has
     * not passed yet, otherwise from tomorrow, so the days it was not active are not caught up.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-29
     * @param user           the person who starts the duty and becomes its approver
     * @param organizationId the organization of the request
     * @param dutyId         the duty id
     * @param request        the version of the duty the person read
     * @return the active duty with its current version
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when the user is an agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_DTY_001 when the organization has
     *         no such duty, SKL_NF_001 when it no longer has the repository
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_DTY_002 when the person read
     *         another version than the stored one, also when the duty is already active
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_DTY_003, SKL_DTY_004, APP_VAL_002
     *         or SKL_VAL_002 when the agent, the named person or the repository cannot be used now
     */
    DutyDetailResponse startDuty(User user, UUID organizationId, UUID dutyId, DutyStartRequest request);

    /**
     * Purpose:
     * Stops a duty, whatever its status is, and cancels its open run. The approver stays as it is.
     *
     * Bigger picture:
     * This is the emergency button, so it asks for no version and does not check the agent, the named person or the
     * repository. A change that is being saved is waited for, and the newest state is stopped. The open run, queued or
     * running, is cancelled in the same transaction, so its session can neither start nor finish it afterwards; a run
     * that has ended keeps its end. Stopping a stopped duty changes nothing on the duty and keeps the version, but
     * cancels a run that is still open. A start that is already waiting can still make the duty active after it;
     * another stop then stops it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-29
     * @param user           the person who stops the duty
     * @param organizationId the organization of the request
     * @param dutyId         the duty id
     * @return the stopped duty with its current version
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when the user is an agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_DTY_001 when the organization has
     *         no such duty
     */
    DutyDetailResponse stopDuty(User user, UUID organizationId, UUID dutyId);

    /**
     * Purpose:
     * Settles the daily start of a duty for a day, so that no other call settles the same day again.
     *
     * Bigger picture:
     * Of several calls for one day only one gets true, and only that one may act on the day. The settled day never
     * moves back. The call takes no user and checks no access: the server calls it, not a person. It changes neither
     * the version nor the time of the last change, so a person's save does not conflict with it. A
     * {@link com.korur.oba.apps.skills.duty.entity.Duty} loaded earlier in the transaction keeps its old lastRunDay, so
     * the caller runs every check on the duty before this call.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param organizationId the organization of the duty
     * @param dutyId         the duty id
     * @param day            the calendar day in UTC to settle
     * @return true when this call settled the day; false when that day or a later one was settled before, or when the
     *         organization has no such duty
     * @throws org.springframework.transaction.IllegalTransactionStateException when the caller has no transaction,
     *         because the day must be settled together with what the caller does for it
     */
    boolean settleRunDay(UUID organizationId, UUID dutyId, LocalDate day);

    /**
     * Purpose:
     * Settles the day on which the server checked a duty for a day without a run, so that no other call settles the
     * same day again.
     *
     * Bigger picture:
     * Of several calls for one day only one gets true, and only that one may act on the check. Settling never moves
     * the checked day back; only {@link #clearCheckedDays} removes it. The call takes no user and checks no access:
     * only the server may call it, never a person. It changes neither the version nor the time of the last change, so a
     * person's save does not conflict with it. The call replaces the day of the check before it, so a caller that needs
     * that day must read the duty before this call. A {@link com.korur.oba.apps.skills.duty.entity.Duty} loaded earlier
     * in the transaction keeps its old lastCheckedDay, also after the call, so it still tells when the duty was checked
     * before, but not whether this call settled the day: only the answer does.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param organizationId the organization of the duty
     * @param dutyId         the duty id
     * @param day            the calendar day in UTC to settle
     * @return true when this call settled the day; false when that day or a later one was settled before, or when the
     *         organization has no such duty
     * @throws org.springframework.transaction.IllegalTransactionStateException when the caller has no transaction,
     *         because the day must be settled together with what the caller does for it
     */
    boolean settleCheckedDay(UUID organizationId, UUID dutyId, LocalDate day);

    /**
     * Purpose:
     * Removes the checked day of every duty, so that each duty counts as never checked for a day without a run.
     *
     * Bigger picture:
     * Only the server itself may call this, and no request may reach it: it takes no user, checks no access and changes
     * the duties of all organizations. It changes neither the version nor the time of the last change, so a person's
     * save does not conflict with it. It opens a transaction when the caller has none.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @return the number of duties whose checked day was removed, 0 when none had one
     */
    int clearCheckedDays();
}
