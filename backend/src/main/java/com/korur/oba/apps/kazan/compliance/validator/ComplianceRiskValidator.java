package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskReviewCreateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskReviewOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Checks risk lookups, the approval and acceptance rules and the reviews of a risk.
 *
 * Bigger picture:
 * Holds the business rules of the risk register, so the risk and risk link services ask one place. Of the other
 * domains it reads only the organization members, through {@link OrganizationMemberQueryService}, to check the
 * owner of a risk and the reviewers of a review, their memberships and positions; it reads no vulnerability or control service, so the risk query service can use
 * {@link #ensureRiskExists} while the vulnerability domain reads risks through that query service. The control and
 * vulnerability links of a risk are checked by {@link ComplianceRiskLinkValidator} instead.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
@Component
@RequiredArgsConstructor
public class ComplianceRiskValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskValidator.class);

    // Reads live risks scoped by organization.
    private final ComplianceRiskRepository riskRepository;

    // Business calendar that decides what today is for the approval and review dates.
    private final BusinessCalendar businessCalendar;

    // Answers whether an owner or a reviewer is an active member of the organization.
    private final OrganizationMemberQueryService organizationMemberQueryService;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization has the risk and returns it. A risk of another organization is a missing one, so its
     * existence does not leak.
     *
     * Bigger picture:
     * Used by the risk reads and writes that name one risk. The lookup is scoped by organization and leaves deleted
     * risks out, which keeps one tenant from reading or changing another tenant's register.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param riskId ID of the risk
     * @return the risk
     * @throws NotFoundException if the organization has no risk with the ID
     */
    public ComplianceRisk ensureRiskExists(UUID organizationId, UUID riskId) {
        Optional<ComplianceRisk> risk = riskRepository.findByIdAndOrganizationId(riskId, organizationId);
        // Another organization's risk reads as missing, so its existence does not leak.
        if (risk.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.RISK_NOT_FOUND,
                    riskId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_RISK_FOUND,
                    Map.of(ComplianceRiskConstant.FIELD_RISK_ID, riskId));
        }
        return risk.get();
    }

    /**
     * Purpose:
     * Ensures the organization has the risk and returns it locked until the transaction ends.
     *
     * Bigger picture:
     * Used by the risk edit and the risk review before {@link #ensureVersion}: a second write based on the same
     * version waits for the first, then sees the raised version and is refused with 409. A risk of another
     * organization or a deleted one reads as missing, so its existence does not leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId organization of the request
     * @param riskId ID of the risk
     * @return the locked risk
     * @throws NotFoundException if the organization has no risk with the ID
     */
    public ComplianceRisk ensureRiskExistsForUpdate(UUID organizationId, UUID riskId) {
        Optional<ComplianceRisk> risk = riskRepository.findByIdAndOrganizationIdForUpdate(riskId, organizationId);
        // Another organization's risk reads as missing, so its existence does not leak.
        if (risk.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.RISK_NOT_FOUND,
                    riskId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_RISK_FOUND,
                    Map.of(ComplianceRiskConstant.FIELD_RISK_ID, riskId));
        }
        return risk.get();
    }

    /**
     * Purpose:
     * Ensures a client write of a risk is based on the version stored now.
     *
     * Bigger picture:
     * Two admins can open the same risk and save one after the other. Every client
     * write sends the version it read, from {@link ComplianceRisk#getVersion()}; when the stored
     * version differs, someone changed the risk since, and the write is refused with
     * 409 instead of overwriting that change unseen. A change of its asset, requirement or
     * vulnerability links bumps the version too, so a stale link replace is refused the
     * same way. The error values carry the
     * stored version, so the client can tell the user to reload. Imports and other
     * server-side writes do not call this check, since they read the risk in the same
     * transaction they write it in.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request, for the log
     * @param risk the loaded risk
     * @param version the version the client sent; a body without it is refused with 422 before this check
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_COMPLIANCE_RISK_VERSION_OUTDATED} if
     *         the version differs from the stored one
     */
    public void ensureVersion(UUID organizationId, ComplianceRisk risk, long version) {
        // Goal: no admin silently overwrites another admin's edit of the same risk.
        // A different number means someone saved the risk after this client read it, so we refuse with 409.
        if (version != risk.getVersion()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.VERSION_OUTDATED,
                    risk.getId(), organizationId, version, risk.getVersion());
            Map<String, Object> errorValues = new HashMap<>();
            errorValues.put(ComplianceRiskConstant.FIELD_RISK_ID, risk.getId().toString());
            errorValues.put(ComplianceRiskConstant.FIELD_VERSION, risk.getVersion());
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED, errorValues);
        }
    }

    /**
     * Purpose:
     * Ensures an approved risk has its approval date, not after today on the business calendar, and its approvers, a
     * draft neither, and a risk under review both or neither. The database checks the presence too, but not the date.
     *
     * Bigger picture:
     * Approval by the risk owners is what ISO/IEC 27001 asks of the risk treatment plan, so an approved risk must say
     * when and by whom. A date in the future would claim an approval that has not happened yet. Today is the day of
     * {@link BusinessCalendar}, where the risk owners meet, so an approval given in the morning in Istanbul is not
     * refused as a future one while it is still yesterday in UTC. A risk under review keeps its last approval
     * visible while the owners reassess it, or has none when it was never approved.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-09
     * @param approval the approval state
     * @param approvedOn the approval date, or null
     * @param approvedBy the stripped approvers, null when none or blank
     * @throws ValidationException if the fields do not match the approval state
     */
    public void validateApproval(ComplianceRiskApproval approval, LocalDate approvedOn, String approvedBy) {
        LocalDate today = businessCalendar.today();
        // A full approval has a date that is not in the future and an approver; no approval has neither.
        boolean fullApproval = approvedOn != null && !approvedOn.isAfter(today) && approvedBy != null;
        boolean noApproval = approvedOn == null && approvedBy == null;
        boolean consistent;
        if (approval == ComplianceRiskApproval.APPROVED) {
            // An approved risk needs the full approval.
            consistent = fullApproval;
        } else if (approval == ComplianceRiskApproval.IN_REVIEW) {
            // A risk under review keeps its last full approval or has none.
            consistent = fullApproval || noApproval;
        } else {
            // A draft carries neither an approval date nor an approver.
            consistent = noApproval;
        }
        // A consistent approval passes.
        if (consistent) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceRiskExceptionLogConstant.RISK_APPROVAL_INCONSISTENT, approval, approvedOn,
                approvedBy != null);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_APPROVAL_INCONSISTENT,
                Map.of(ComplianceRiskConstant.FIELD_APPROVAL, approval));
    }

    /**
     * Purpose:
     * Ensures a risk treated by acceptance has an acceptance justification. Another treatment may keep one, so a change
     * back to acceptance finds it again.
     *
     * Bigger picture:
     * An accepted risk stays in place untreated, so the register must record why the organization takes it. Checked on
     * every write before the risk is saved.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param treatment the treatment option
     * @param acceptanceJustification the stripped justification, null when none or blank
     * @throws ValidationException if the treatment is ACCEPTANCE and there is no justification
     */
    public void validateAcceptance(ComplianceRiskTreatment treatment, String acceptanceJustification) {
        // Only an accepted risk needs a justification, and this one is either not accepted or has one.
        if (treatment != ComplianceRiskTreatment.ACCEPTANCE || acceptanceJustification != null) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceRiskExceptionLogConstant.RISK_ACCEPTANCE_JUSTIFICATION_MISSING, treatment);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED,
                Map.of(ComplianceRiskConstant.FIELD_TREATMENT, treatment));
    }

    /**
     * Purpose:
     * Ensures the owner a risk write names is a person who is an active member of the organization.
     *
     * Bigger picture:
     * The owner approves the treatment plan and accepts the residual risk (ISO/IEC 27001 6.1.3 f), which only a
     * person who is a member of the organization can do, so an agent never owns a risk. A disabled membership counts
     * as none, and an unknown user reads the same as
     * a member of another organization, so the answer reveals nothing outside the tenant. A create and an update both
     * check it, so a risk whose owner left is saved again only with a new owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param ownerId the user id of the owner
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_RISK_OWNER_NOT_MEMBER} if the
     *         owner is no active member of the organization or is an agent
     */
    public void ensureOwnerIsMember(UUID organizationId, UUID ownerId) {
        // A person who is an active member of the organization may own its risks.
        if (isPersonActiveMember(organizationId, ownerId)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.OWNER_NOT_MEMBER,
                ownerId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_OWNER_NOT_MEMBER,
                Map.of(ComplianceRiskConstant.FIELD_OWNER_ID, ownerId.toString()));
    }

    /**
     * Purpose:
     * Ensures the owner a risk write names does not hold the internal auditor position in the organization.
     *
     * Bigger picture:
     * ISO/IEC 27001 9.2 asks that internal auditors are objective and impartial in the audit process. An auditor who
     * owned a risk would audit their own treatment of it, so a member who holds
     * {@link OrganizationMemberPosition#INTERNAL_AUDITOR} owns no risk. A create and an update both check it, so a
     * risk whose owner became an auditor is saved again only with a new owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param ownerId the user id of the owner
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_RISK_OWNER_INTERNAL_AUDITOR}
     *         if the owner holds the internal auditor position
     */
    public void ensureOwnerIsNotInternalAuditor(UUID organizationId, UUID ownerId) {
        Map<UUID, List<OrganizationMemberPosition>> positions =
                organizationMemberQueryService.findPositionsByUserIds(organizationId, List.of(ownerId));
        List<OrganizationMemberPosition> ownerPositions = positions.getOrDefault(ownerId, List.of());
        // An owner who is no internal auditor may own the risk.
        if (!ownerPositions.contains(OrganizationMemberPosition.INTERNAL_AUDITOR)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.OWNER_INTERNAL_AUDITOR,
                ownerId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_OWNER_INTERNAL_AUDITOR,
                Map.of(ComplianceRiskConstant.FIELD_OWNER_ID, ownerId.toString()));
    }

    /**
     * Checks a review of a risk and returns its reviewers.
     *
     * Step 1 - Check the version:
     * The review changes the risk's approval and review dates, so it is refused with 409 like an edit when the risk
     * changed since the client read it, through {@link #ensureVersion}.
     *
     * Step 2 - Check the review day:
     * A review records a meeting that took place, so its day is not after today on the business calendar, the day
     * of the risk owners' meeting (KAZ_VAL_097).
     *
     * Step 3 - Check the next review day:
     * Risks are reassessed at planned intervals: the next review lies after the review day and at most 24 months
     * after it (KAZ_VAL_098).
     *
     * Step 4 - Resolve the reviewers:
     * The requested reviewers, duplicates collapsed, or the member who records the review when none are named. Each
     * must be a person who is an active member of the organization, never an agent; the review is refused naming
     * every one who is not (KAZ_VAL_099), and an unknown user reads the same way, so the check reveals nothing about other organizations.
     *
     * Step 5 - Check the owner takes part in an approval:
     * The risk owner approves the treatment plan and accepts the residual risk (ISO/IEC 27001 6.1.3 f), so an
     * APPROVED or RESIDUAL_ACCEPTED review must count the owner among its reviewers, after the default to the actor
     * (KAZ_VAL_101). CHANGED and NO_CHANGE record a reassessment and may be held without the owner.
     *
     * Step 6 - Check no internal auditor approves:
     * ISO/IEC 27001 9.2 asks that internal auditors are objective and impartial, so an APPROVED or RESIDUAL_ACCEPTED
     * review names no member who holds the internal auditor position (KAZ_VAL_103). The positions of all reviewers
     * are read in one query. A reassessment may still be held with an auditor present.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param risk the loaded risk
     * @param request the review
     * @param actor the member who records the review
     * @return the reviewers, in the order of the request
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_COMPLIANCE_RISK_VERSION_OUTDATED} if the
     *         risk changed since the client read it
     * @throws ValidationException if a date is out of range, a reviewer is no active member of the organization, the
     *         owner is missing from an approval or an internal auditor takes part in one
     */
    public List<User> ensureReviewIsValid(UUID organizationId, ComplianceRisk risk,
                                          ComplianceRiskReviewCreateRequest request, User actor) {
        // 1. Refuse a review based on an older version of the risk.
        ensureVersion(organizationId, risk, request.version());
        // 2. Refuse a review dated after today on the business calendar.
        LocalDate today = businessCalendar.today();
        ensureReviewDayHasPassed(risk, request.reviewedOn(), today);
        // 3. Refuse a next review that is not after the review or lies too far after it.
        ensureNextReviewIsPlannedInRange(risk, request.reviewedOn(), request.nextReviewOn());
        // 4. Take the named reviewers, or the actor when none are named, and keep only active members.
        List<UUID> wantedReviewers = selectWantedReviewers(request.reviewerIds(), actor);
        List<User> reviewers = findReviewersOfTheOrganization(organizationId, wantedReviewers);
        // 5. Refuse an approval or an acceptance the owner took no part in.
        ensureOwnerTakesPartInApproval(risk, request.outcome(), wantedReviewers);
        // 6. Refuse an approval or an acceptance an internal auditor took part in.
        ensureNoInternalAuditorApproves(organizationId, risk, request.outcome(), wantedReviewers);
        return reviewers;
    }

    /**
     * Purpose:
     * Ensures a review that approves the risk or accepts its residual risk names no member who holds the internal
     * auditor position.
     *
     * Bigger picture:
     * ISO/IEC 27001 9.2 asks that internal auditors are objective and impartial, so they do not approve the treatment
     * they later audit. The positions of all reviewers are read in one query, and only for an approving review.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param risk the reviewed risk, for the log
     * @param outcome the outcome of the review
     * @param reviewerIds the effective reviewer ids, after the default to the actor
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_RISK_REVIEW_INTERNAL_AUDITOR}
     *         naming the reviewers who hold the internal auditor position
     */
    private void ensureNoInternalAuditorApproves(UUID organizationId, ComplianceRisk risk,
                                                 ComplianceRiskReviewOutcome outcome, List<UUID> reviewerIds) {
        boolean approvesOrAccepts = outcome == ComplianceRiskReviewOutcome.APPROVED
                || outcome == ComplianceRiskReviewOutcome.RESIDUAL_ACCEPTED;
        // A reassessment may be held with an auditor present, so its reviewers' positions are not read.
        if (!approvesOrAccepts) {
            return;
        }
        Map<UUID, List<OrganizationMemberPosition>> positions =
                organizationMemberQueryService.findPositionsByUserIds(organizationId, reviewerIds);
        List<String> auditors = new ArrayList<>();
        // Name every reviewer who holds the internal auditor position, in the order of the review.
        for (UUID reviewerId : reviewerIds) {
            List<OrganizationMemberPosition> reviewerPositions = positions.getOrDefault(reviewerId, List.of());
            if (reviewerPositions.contains(OrganizationMemberPosition.INTERNAL_AUDITOR)) {
                auditors.add(reviewerId.toString());
            }
        }
        // No internal auditor among the reviewers, so they may approve.
        if (auditors.isEmpty()) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.REVIEW_INTERNAL_AUDITORS,
                risk.getId(), outcome, auditors);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_REVIEW_INTERNAL_AUDITOR,
                Map.of(ComplianceRiskConstant.FIELD_REVIEWER_IDS, auditors));
    }

    /**
     * Purpose:
     * Ensures a review that approves the risk or accepts its residual risk counts the risk owner among its reviewers.
     *
     * Bigger picture:
     * ISO/IEC 27001 6.1.3 f asks the risk owner to approve the treatment plan and accept the residual risk, so a
     * record of that approval without the owner would not be one. Reviews that only reassess the risk need no owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param risk the reviewed risk
     * @param outcome the outcome of the review
     * @param reviewerIds the effective reviewer ids, after the default to the actor
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_RISK_REVIEW_OWNER_MISSING} if
     *         the outcome approves or accepts and the owner is not a reviewer
     */
    private void ensureOwnerTakesPartInApproval(ComplianceRisk risk, ComplianceRiskReviewOutcome outcome,
                                                List<UUID> reviewerIds) {
        boolean approvesOrAccepts = outcome == ComplianceRiskReviewOutcome.APPROVED
                || outcome == ComplianceRiskReviewOutcome.RESIDUAL_ACCEPTED;
        // A reassessment needs no owner, and an approval the owner took part in passes.
        if (!approvesOrAccepts || reviewerIds.contains(risk.getOwnerId())) {
            return;
        }
        List<String> reviewerTexts = new ArrayList<>();
        for (UUID reviewerId : reviewerIds) {
            reviewerTexts.add(reviewerId.toString());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.REVIEW_OWNER_MISSING,
                risk.getId(), risk.getOwnerId(), outcome, reviewerTexts);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_REVIEW_OWNER_MISSING,
                Map.of(ComplianceRiskConstant.FIELD_REVIEWER_IDS, reviewerTexts));
    }

    /**
     * Purpose:
     * Ensures a review day is not after today on the business calendar.
     *
     * Bigger picture:
     * A review in the future would record an approval that has not happened yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param risk the reviewed risk, for the log
     * @param reviewedOn the review day
     * @param today the current day on the business calendar
     * @throws ValidationException if the review day is after today
     */
    private void ensureReviewDayHasPassed(ComplianceRisk risk, LocalDate reviewedOn, LocalDate today) {
        // A review on or before today passes.
        if (!reviewedOn.isAfter(today)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.REVIEW_DATE_IN_FUTURE,
                risk.getId(), reviewedOn, today);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_REVIEW_DATE_IN_FUTURE,
                Map.of(ComplianceRiskConstant.FIELD_REVIEWED_ON, reviewedOn.toString()));
    }

    /**
     * Purpose:
     * Ensures the next review lies after the review day and at most 24 months after it.
     *
     * Bigger picture:
     * ISO/IEC 27001 asks for risk assessment at planned intervals; a plan that ends before the review, or lies more
     * than two years away, is no plan the register should accept.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param risk the reviewed risk, for the log
     * @param reviewedOn the review day
     * @param nextReviewOn the planned day of the next review
     * @throws ValidationException if the next review is not in range
     */
    private void ensureNextReviewIsPlannedInRange(ComplianceRisk risk, LocalDate reviewedOn, LocalDate nextReviewOn) {
        LocalDate latestNextReview = reviewedOn.plusMonths(ComplianceRiskConstant.NEXT_REVIEW_MAX_MONTHS);
        // A next review after the review day and not past the latest allowed day passes.
        if (nextReviewOn.isAfter(reviewedOn) && !nextReviewOn.isAfter(latestNextReview)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceRiskExceptionLogConstant.NEXT_REVIEW_OUT_OF_RANGE, risk.getId(), reviewedOn, nextReviewOn);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_NEXT_REVIEW_OUT_OF_RANGE,
                Map.of(ComplianceRiskConstant.FIELD_NEXT_REVIEW_ON, nextReviewOn.toString()));
    }

    /**
     * Purpose:
     * Lists the users a review names, each once in the order of the request, or the actor when it names none.
     *
     * Bigger picture:
     * A member who records a review alone need not name themself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param reviewerIds the requested reviewer ids, null or empty when none
     * @param actor the member who records the review
     * @return the wanted reviewer ids, never empty
     */
    private static List<UUID> selectWantedReviewers(List<UUID> reviewerIds, User actor) {
        Set<UUID> wantedReviewers = new LinkedHashSet<>();
        // No named reviewer means the member who records the review reviewed alone.
        if (reviewerIds == null || reviewerIds.isEmpty()) {
            wantedReviewers.add(actor.getId());
            return new ArrayList<>(wantedReviewers);
        }
        // Keep each named reviewer once, in the order of the request.
        for (UUID reviewerId : reviewerIds) {
            wantedReviewers.add(reviewerId);
        }
        return new ArrayList<>(wantedReviewers);
    }

    /**
     * Purpose:
     * Returns the users behind the wanted reviewer ids when every one is a person who is an active member of the
     * organization, and refuses the review naming those who are not.
     *
     * Bigger picture:
     * Only people who are members of the organization review its risks; an agent never does. A disabled membership counts as none, and an unknown user
     * reads the same as a member of another organization, so the answer reveals nothing outside the tenant.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param wantedReviewers the wanted reviewer ids, each once
     * @return the reviewers, in the order of the ids
     * @throws ValidationException naming the reviewerIds that are no active member of the organization or are agents
     */
    private List<User> findReviewersOfTheOrganization(UUID organizationId, List<UUID> wantedReviewers) {
        List<User> reviewers = new ArrayList<>();
        List<String> outsiders = new ArrayList<>();
        // Look up each wanted reviewer's membership; a missing or disabled one, or an agent, makes the user an outsider.
        for (UUID reviewerId : wantedReviewers) {
            Optional<OrganizationMember> membership =
                    organizationMemberQueryService.findMember(organizationId, reviewerId);
            if (membership.isPresent() && membership.get().getStatus() == OrganizationMemberStatus.ACTIVE
                    && !AgentValidator.isAgent(membership.get().getUser())) {
                reviewers.add(membership.get().getUser());
            } else {
                outsiders.add(reviewerId.toString());
            }
        }
        // Every reviewer is a member, so the review may name them.
        if (outsiders.isEmpty()) {
            return reviewers;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceRiskExceptionLogConstant.REVIEWERS_NOT_MEMBERS,
                outsiders, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_REVIEWER_NOT_MEMBER,
                Map.of(ComplianceRiskConstant.FIELD_REVIEWER_IDS, outsiders));
    }

    /**
     * Purpose:
     * Answers whether a user is a person, not an agent, with an active membership in the organization.
     *
     * Bigger picture:
     * The owner of a risk answers for it, so a missing or disabled membership counts as none and an agent never
     * qualifies.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param userId the user
     * @return true when the user is a person with an active membership in the organization
     */
    private boolean isPersonActiveMember(UUID organizationId, UUID userId) {
        Optional<OrganizationMember> membership = organizationMemberQueryService.findMember(organizationId, userId);
        // A missing or disabled membership makes the user no member.
        if (membership.isEmpty() || membership.get().getStatus() != OrganizationMemberStatus.ACTIVE) {
            return false;
        }
        // An agent is a member but never answers for a risk.
        return !AgentValidator.isAgent(membership.get().getUser());
    }
}
