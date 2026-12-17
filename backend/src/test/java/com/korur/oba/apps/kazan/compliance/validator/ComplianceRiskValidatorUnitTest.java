package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskApprovalCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskReviewCreateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskReviewOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins the risk rules: a lookup never leaks another organization's risk, an approval has its date (not in the future)
 * and approvers, a draft neither and a risk in review both or neither, an acceptance has a justification, an edit is
 * based on the stored version, and a review has a past day, a next review in range and member reviewers.
 *
 * Bigger picture:
 * The risk register is what an organization presents for ISO/IEC 27001 risk assessment and treatment; the validator
 * keeps these rules in one place, so the risk services only orchestrate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Risk rules of the compliance register")
class ComplianceRiskValidatorUnitTest {

    // The business day of the fixed clock in Istanbul, the latest valid approval and review date. The clock stands
    // at 23:30 UTC on 2026-12-06, which is already 02:30 on 2026-12-07 in Istanbul.
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);

    // The UTC day of the fixed clock, one day behind the business day.
    private static final LocalDate UTC_DAY = LocalDate.of(2026, 12, 6);

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The risk every lookup asks for.
    private final UUID riskId = UUID.randomUUID();

    // Answers the risk lookups, scoped to the organization.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Answers whether a reviewer is a member of the organization.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test, built in setUp with a fixed clock.
    private ComplianceRiskValidator validator;

    /**
     * Purpose:
     * Builds the validator on a business calendar whose clock is fixed late on 2026-12-06 in UTC, early on
     * 2026-12-07 in Istanbul.
     *
     * Bigger picture:
     * The approval and review dates may not lie in the future, so a fixed clock makes today and tomorrow exact, and
     * a clock between the UTC and the Istanbul midnight shows which day counts.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-06T23:30:00Z"), ZoneOffset.UTC);
        validator = new ComplianceRiskValidator(riskRepository, new BusinessCalendar(clock),
                organizationMemberQueryService, loggingService);
    }

    /**
     * Purpose:
     * Checks that the exception carries the expected Kazan error code.
     *
     * Bigger picture:
     * Clients map the error code to their message, so each refusal must answer the code the API documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param exception the exception the validator threw
     * @param error the error whose code is expected
     */
    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
        assertThat(((ApplicationException) exception).getErrorCode()).isEqualTo(error.getCode());
    }

    /**
     * Purpose:
     * Groups the single risk lookup by ID within the organization.
     *
     * Bigger picture:
     * Every risk endpoint starts with this lookup, so it decides whether another organization's risk can leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Looking up one risk of the organization")
    class EnsureRiskExists {

        /**
         * Purpose:
         * Checks that a risk of the organization is returned as stored.
         *
         * Bigger picture:
         * Callers work on the entity the lookup returns, so it must be the stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A risk of the organization is returned as stored")
        void riskOfTheOrganization_isReturnedAsStored() {
            // Arrange: the organization owns the risk.
            ComplianceRisk storedRisk = ComplianceRisk.builder().id(riskId).build();
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.of(storedRisk));

            // Act: a risk endpoint looks the risk up.
            ComplianceRisk foundRisk = validator.ensureRiskExists(organizationId, riskId);

            // Assert: the stored risk comes back.
            assertThat(foundRisk).isSameAs(storedRisk);
        }

        /**
         * Purpose:
         * Checks that a risk the organization does not own answers not found (KAZ_NOT_026).
         *
         * Bigger picture:
         * Answering not found instead of forbidden keeps another organization's risks invisible.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A risk the organization does not own reads as missing")
        void riskOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no risk with the ID.
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the risk code.
            assertThatThrownBy(() -> validator.ensureRiskExists(organizationId, riskId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_RISK_FOUND));
        }
    }

    /**
     * Purpose:
     * Groups the locked lookup of one risk that the risk edit and the risk review use.
     *
     * Bigger picture:
     * The lock makes a second write based on the same version wait and then fail its version check, so it must
     * answer the same risk and the same 404 as the plain lookup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Nested
    @DisplayName("Locking one risk of the organization for a write")
    class EnsureRiskExistsForUpdate {

        /**
         * Purpose:
         * Checks that a risk of the organization is returned from the locked lookup.
         *
         * Bigger picture:
         * The edit and the review work on the locked entity, so it must be the stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A risk of the organization is returned from the locked lookup")
        void riskOfTheOrganization_isReturnedLocked() {
            // Arrange: the organization owns the risk, answered by the locked lookup.
            ComplianceRisk storedRisk = ComplianceRisk.builder().id(riskId).build();
            when(riskRepository.findByIdAndOrganizationIdForUpdate(riskId, organizationId))
                    .thenReturn(Optional.of(storedRisk));

            // Act: a risk write locks the risk.
            ComplianceRisk foundRisk = validator.ensureRiskExistsForUpdate(organizationId, riskId);

            // Assert: the stored risk comes back.
            assertThat(foundRisk).isSameAs(storedRisk);
        }

        /**
         * Purpose:
         * Checks that a risk the organization does not own answers not found (KAZ_NOT_026) under the lock too.
         *
         * Bigger picture:
         * Answering not found instead of forbidden keeps another organization's risks invisible.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A risk the organization does not own reads as missing under the lock too")
        void riskOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no risk with the ID.
            when(riskRepository.findByIdAndOrganizationIdForUpdate(riskId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the risk code.
            assertThatThrownBy(() -> validator.ensureRiskExistsForUpdate(organizationId, riskId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_RISK_FOUND));
        }
    }

    /**
     * Purpose:
     * Groups the rule that accepting a risk needs a justification.
     *
     * Bigger picture:
     * Accepting a risk instead of treating it is a decision an auditor asks to see justified.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Requiring a justification for an accepted risk")
    class ValidateAcceptance {

        /**
         * Purpose:
         * Checks that an acceptance with a justification passes, and another treatment without one.
         *
         * Bigger picture:
         * Only acceptance needs the justification.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An acceptance with a justification, and another treatment without one, are accepted")
        void acceptanceWithJustificationOrOtherTreatment_isAccepted() {
            // Act and Assert: an acceptance with its justification passes.
            assertThatCode(() -> validator.validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, "Low impact"))
                    .doesNotThrowAnyException();

            // Act and Assert: a reduction needs no justification.
            assertThatCode(() -> validator.validateAcceptance(ComplianceRiskTreatment.REDUCTION, null))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that an acceptance without a justification fails with KAZ_VAL_070.
         *
         * Bigger picture:
         * The register must never hold an accepted risk without its reason.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An acceptance without a justification is refused")
        void acceptanceWithoutJustification_isRefused() {
            // Act and Assert: the check refuses with the justification code.
            assertThatThrownBy(() -> validator.validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, null))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED));
        }
    }

    /**
     * Purpose:
     * Groups the checks of the version a client write of a risk is based on.
     *
     * Bigger picture:
     * The version check keeps two admins from overwriting each other's edit of the same risk unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Refusing a risk edit based on an outdated version")
    class EnsureVersion {

        // The ID of the risk the cases check.
        private final UUID riskId = UUID.randomUUID();

        /**
         * Purpose:
         * Builds the risk the version cases edit, stored at version 3.
         *
         * Bigger picture:
         * Every version case compares the client's version with this stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @return the stored risk
         */
        private ComplianceRisk aRiskAtVersion3() {
            return ComplianceRisk.builder().id(riskId).version(3L).build();
        }

        /**
         * Purpose:
         * Checks that the stored version passes and nothing is logged.
         *
         * Bigger picture:
         * A client that read the risk as it is now may write it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on the stored version is accepted without a refusal log")
        void storedVersion_isAccepted() {
            // Arrange: the risk is stored at version 3.
            ComplianceRisk storedRisk = aRiskAtVersion3();

            // Act and Assert: an edit based on version 3 passes, and nothing is refused.
            assertThatCode(() -> validator.ensureVersion(organizationId, storedRisk, 3L)).doesNotThrowAnyException();
            verifyNoInteractions(loggingService);
        }

        /**
         * Purpose:
         * Checks that an older version is refused with KAZ_STA_033, the risk ID and the stored version.
         *
         * Bigger picture:
         * Someone saved the risk after the client read it, so the client must reload first.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on an older version is refused naming the risk and the stored version")
        void olderVersion_isRefusedWithTheStoredVersion() {
            // Arrange: the risk is stored at version 3.
            ComplianceRisk storedRisk = aRiskAtVersion3();

            // Act and Assert: an edit based on version 2 is refused with the stored version.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedRisk, 2L))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED.getCode());
                        assertThat(exception.getErrorValues())
                                .containsEntry("version", 3L)
                                .containsEntry("riskId", riskId.toString());
                    });
        }

        /**
         * Purpose:
         * Checks that a version newer than the stored one is refused too.
         *
         * Bigger picture:
         * No client can have read a version that was never stored, so it is not trusted either.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on a version that was never stored is refused")
        void newerVersion_isRefused() {
            // Arrange: the risk is stored at version 3.
            ComplianceRisk storedRisk = aRiskAtVersion3();

            // Act and Assert: an edit based on version 4 is refused.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedRisk, 4L))
                    .isInstanceOf(ConflictException.class);
        }
    }

    /**
     * Purpose:
     * Groups the checks of a review: the version, the review day, the next review day and the reviewers.
     *
     * Bigger picture:
     * A review is the dated reassessment of a risk, so it must be dated, planned and signed by members, and it
     * never approves: only the risk owner does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    @Nested
    @DisplayName("Checking a review of a risk")
    class EnsureReviewIsValid {

        // The member who records the review.
        private final User actor = aUser();

        // The reviewed risk, stored at version 2.
        private final ComplianceRisk risk = ComplianceRisk.builder().id(riskId).version(2L).build();

        /**
         * Purpose:
         * Builds a user with a fresh ID.
         *
         * Bigger picture:
         * Reviewers and the actor differ only by ID in these cases.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @return the user
         */
        private static User aUser() {
            return User.builder().id(UUID.randomUUID()).build();
        }

        /**
         * Purpose:
         * Makes the user an active member of the organization of the test.
         *
         * Bigger picture:
         * The validator asks the organization domain for every reviewer.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @param user the user
         * @param status the membership status
         */
        private void givenMember(User user, OrganizationMemberStatus status) {
            OrganizationMember member = OrganizationMember.builder().user(user).status(status).build();
            when(organizationMemberQueryService.findMember(organizationId, user.getId())).thenReturn(Optional.of(member));
        }

        /**
         * Purpose:
         * Builds a review request at version 2 with the given days and reviewers.
         *
         * Bigger picture:
         * Each case changes one field of an otherwise valid review.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @param reviewedOn the review day
         * @param nextReviewOn the next review day
         * @param reviewerIds the reviewer IDs, null for none
         * @return the request
         */
        private static ComplianceRiskReviewCreateRequest aReview(LocalDate reviewedOn, LocalDate nextReviewOn,
                                                                 List<UUID> reviewerIds) {
            return new ComplianceRiskReviewCreateRequest(reviewedOn, ComplianceRiskReviewOutcome.NO_CHANGE,
                    "Reviewed in the risk meeting.", reviewerIds, nextReviewOn, 2L);
        }

        /**
         * Purpose:
         * Builds a review request at version 2 with the given days, reviewers and outcome.
         *
         * Bigger picture:
         * The owner rule depends on the outcome, so its cases choose one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         * @param reviewedOn the review day
         * @param nextReviewOn the next review day
         * @param reviewerIds the reviewer IDs, null for none
         * @param outcome the outcome
         * @return the request
         */
        private static ComplianceRiskReviewCreateRequest aReview(LocalDate reviewedOn, LocalDate nextReviewOn,
                                                                 List<UUID> reviewerIds,
                                                                 ComplianceRiskReviewOutcome outcome) {
            return new ComplianceRiskReviewCreateRequest(reviewedOn, outcome, "Reviewed in the risk meeting.",
                    reviewerIds, nextReviewOn, 2L);
        }

        /**
         * Purpose:
         * Checks that a review without named reviewers is signed by the actor alone.
         *
         * Bigger picture:
         * A member who reviews alone need not name themself.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A review today without named reviewers is signed by the member who records it")
        void noReviewers_isSignedByTheActor() {
            // Arrange: the actor is an active member and names no reviewer.
            givenMember(actor, OrganizationMemberStatus.ACTIVE);

            // Act: the review is checked.
            List<User> reviewers = validator.ensureReviewIsValid(organizationId, risk,
                    aReview(TODAY, TODAY.plusMonths(12), null), actor);

            // Assert: the actor is the only reviewer.
            assertThat(reviewers).containsExactly(actor);
        }

        /**
         * Purpose:
         * Checks that named reviewers are returned once each in the order of the request.
         *
         * Bigger picture:
         * A double-clicked reviewer must not appear twice in the approvers.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("Named reviewers are returned once each, in the order sent")
        void namedReviewers_areReturnedOnceInOrder() {
            // Arrange: two active members, the second named twice.
            User first = aUser();
            User second = aUser();
            givenMember(first, OrganizationMemberStatus.ACTIVE);
            givenMember(second, OrganizationMemberStatus.ACTIVE);

            // Act: the review is checked.
            List<User> reviewers = validator.ensureReviewIsValid(organizationId, risk,
                    aReview(TODAY, TODAY.plusMonths(24), List.of(first.getId(), second.getId(), second.getId())),
                    actor);

            // Assert: each reviewer appears once, in the order sent.
            assertThat(reviewers).containsExactly(first, second);
        }

        /**
         * Purpose:
         * Checks that a review based on an older version is refused with KAZ_STA_033.
         *
         * Bigger picture:
         * A review changes the risk, so it follows the same version rule as an edit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A review based on an older version is refused as a conflict")
        void olderVersion_isRefused() {
            // Arrange: the risk is now at version 3.
            ComplianceRisk changedRisk = ComplianceRisk.builder().id(riskId).version(3L).build();

            // Act and Assert: the review based on version 2 is refused.
            assertThatThrownBy(() -> validator.ensureReviewIsValid(organizationId, changedRisk,
                    aReview(TODAY, TODAY.plusMonths(12), null), actor))
                    .isInstanceOfSatisfying(ConflictException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED));
        }

        /**
         * Purpose:
         * Checks that a review dated tomorrow on the business calendar fails with KAZ_VAL_097 naming the day.
         *
         * Bigger picture:
         * A review records a meeting that took place.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A review dated tomorrow is refused naming the review day")
        void reviewTomorrow_isRefused() {
            // Act and Assert: a review dated after today on the business calendar is refused.
            LocalDate tomorrow = TODAY.plusDays(1);
            assertThatThrownBy(() -> validator.ensureReviewIsValid(organizationId, risk,
                    aReview(tomorrow, tomorrow.plusMonths(1), null), actor))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_REVIEW_DATE_IN_FUTURE);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceRiskConstant.FIELD_REVIEWED_ON, tomorrow.toString()));
                    });
        }

        /**
         * Purpose:
         * Checks that a review dated today in Istanbul passes while the UTC day is still the day before.
         *
         * Bigger picture:
         * A review records the risk owners' meeting, which takes place on the business calendar.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A review dated the Istanbul day is accepted while that day has not started in UTC")
        void reviewOnBusinessDayAheadOfUtc_isAccepted() {
            // Arrange: the actor is an active member, and the review day is one day after the UTC day of the clock.
            givenMember(actor, OrganizationMemberStatus.ACTIVE);
            LocalDate reviewedOn = UTC_DAY.plusDays(1);

            // Act: the review is checked.
            List<User> reviewers = validator.ensureReviewIsValid(organizationId, risk,
                    aReview(reviewedOn, reviewedOn.plusMonths(6), null), actor);

            // Assert: the review passes, signed by the actor.
            assertThat(reviewers).containsExactly(actor);
        }

        /**
         * Purpose:
         * Checks that a next review on the review day, or more than 24 months after it, fails with KAZ_VAL_098.
         *
         * Bigger picture:
         * Risks are reassessed at planned intervals, so the plan lies after the review and within two years.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A next review on the review day, or one day past 24 months, is refused naming the next review")
        void nextReviewOutOfRange_isRefused() {
            // Act and Assert: a next review on the review day is refused.
            assertThatThrownBy(() -> validator.ensureReviewIsValid(organizationId, risk,
                    aReview(TODAY, TODAY, null), actor))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_NEXT_REVIEW_OUT_OF_RANGE);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceRiskConstant.FIELD_NEXT_REVIEW_ON, TODAY.toString()));
                    });

            // Act and Assert: a next review one day past 24 months is refused.
            assertThatThrownBy(() -> validator.ensureReviewIsValid(organizationId, risk,
                    aReview(TODAY, TODAY.plusMonths(24).plusDays(1), null), actor))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_NEXT_REVIEW_OUT_OF_RANGE));
        }

        /**
         * Purpose:
         * Checks that reviewers without a membership, or with a disabled one, fail with KAZ_VAL_099 naming them.
         *
         * Bigger picture:
         * Only active members of the organization review its risks.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("A reviewer outside the organization or with a disabled membership is refused naming both")
        void outsideOrDisabledReviewers_areRefusedByName() {
            // Arrange: one active member, one disabled member and one user of another organization.
            User member = aUser();
            User disabled = aUser();
            UUID outsiderId = UUID.randomUUID();
            givenMember(member, OrganizationMemberStatus.ACTIVE);
            givenMember(disabled, OrganizationMemberStatus.DISABLED);
            when(organizationMemberQueryService.findMember(organizationId, outsiderId)).thenReturn(Optional.empty());

            // Act and Assert: the review is refused naming the disabled member and the outsider.
            assertThatThrownBy(() -> validator.ensureReviewIsValid(organizationId, risk,
                    aReview(TODAY, TODAY.plusMonths(6), List.of(member.getId(), disabled.getId(), outsiderId)), actor))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_REVIEWER_NOT_MEMBER);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceRiskConstant.FIELD_REVIEWER_IDS,
                                List.of(disabled.getId().toString(), outsiderId.toString())));
                    });
        }

        /**
         * Purpose:
         * Checks that an agent with an active membership fails as a reviewer with KAZ_VAL_099 naming it.
         *
         * Bigger picture:
         * A review records the judgement of people; an agent is a member but never reviews a risk.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("An agent named as reviewer is refused naming it, even with an active membership")
        void agentReviewer_isRefusedByName() {
            // Arrange: one active person and one active agent.
            User person = aUser();
            User agent = User.builder().id(UUID.randomUUID()).kind(UserKind.AGENT).build();
            givenMember(person, OrganizationMemberStatus.ACTIVE);
            givenMember(agent, OrganizationMemberStatus.ACTIVE);

            // Act and Assert: the review is refused naming the agent only.
            assertThatThrownBy(() -> validator.ensureReviewIsValid(organizationId, risk,
                    aReview(TODAY, TODAY.plusMonths(6), List.of(person.getId(), agent.getId())), actor))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_REVIEWER_NOT_MEMBER);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceRiskConstant.FIELD_REVIEWER_IDS, List.of(agent.getId().toString())));
                    });
        }

        /**
         * Purpose:
         * Checks that a recorded review that approves the risk or accepts its residual risk fails with KAZ_VAL_109
         * naming the outcome, even when the risk owner records it.
         *
         * Bigger picture:
         * ISO/IEC 27001 6.1.3 f: only the risk owner approves the treatment plan and accepts the residual risk, with
         * the approve action, so an admin's record never stands in for it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         * @param outcome the approving outcome
         */
        @ParameterizedTest
        @EnumSource(value = ComplianceRiskReviewOutcome.class, names = {"APPROVED", "RESIDUAL_ACCEPTED"})
        @DisplayName("A recorded review that approves or accepts is refused naming the outcome, even from the owner")
        void approvingOutcome_isRefusedNamingTheOutcome(ComplianceRiskReviewOutcome outcome) {
            // Arrange: the actor owns the risk.
            ComplianceRisk ownedRisk = ComplianceRisk.builder().id(riskId).version(2L).ownerId(actor.getId())
                    .build();

            // Act and Assert: the review is refused naming the outcome, before any reviewer is looked up.
            assertThatThrownBy(() -> validator.ensureReviewIsValid(organizationId, ownedRisk,
                    aReview(TODAY, TODAY.plusMonths(12), null, outcome), actor))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception,
                                ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_REVIEW_OUTCOME_RESERVED_FOR_OWNER);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceRiskConstant.FIELD_OUTCOME, outcome));
                    });
            verify(organizationMemberQueryService, never()).findMember(any(), any());
        }

        /**
         * Purpose:
         * Checks that a reassessment passes without the risk owner.
         *
         * Bigger picture:
         * Only an approval or an acceptance is the owner's decision.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @ParameterizedTest
        @EnumSource(value = ComplianceRiskReviewOutcome.class, names = {"CHANGED", "NO_CHANGE"})
        @DisplayName("A reassessment passes without the risk owner")
        void reassessmentWithoutOwner_isAccepted(ComplianceRiskReviewOutcome outcome) {
            // Arrange: another member owns the risk; the actor reviews alone.
            ComplianceRisk ownedRisk = ComplianceRisk.builder().id(riskId).version(2L).ownerId(UUID.randomUUID())
                    .build();
            givenMember(actor, OrganizationMemberStatus.ACTIVE);

            // Act: the review is checked.
            List<User> reviewers = validator.ensureReviewIsValid(organizationId, ownedRisk,
                    aReview(TODAY, TODAY.plusMonths(12), null, outcome), actor);

            // Assert: the actor is the reviewer.
            assertThat(reviewers).containsExactly(actor);
        }

        /**
         * Purpose:
         * Checks that a reassessment may be held with an internal auditor present, without reading positions.
         *
         * Bigger picture:
         * Only an approval or an acceptance is a decision an auditor must stay out of.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @ParameterizedTest
        @EnumSource(value = ComplianceRiskReviewOutcome.class, names = {"CHANGED", "NO_CHANGE"})
        @DisplayName("A reassessment passes with an internal auditor and reads no positions")
        void reassessmentWithInternalAuditor_isAccepted(ComplianceRiskReviewOutcome outcome) {
            // Arrange: the actor reviews alone.
            ComplianceRisk ownedRisk = ComplianceRisk.builder().id(riskId).version(2L).ownerId(UUID.randomUUID())
                    .build();
            givenMember(actor, OrganizationMemberStatus.ACTIVE);

            // Act
            List<User> reviewers = validator.ensureReviewIsValid(organizationId, ownedRisk,
                    aReview(TODAY, TODAY.plusMonths(12), null, outcome), actor);

            // Assert: the review passes and no position is read.
            assertThat(reviewers).containsExactly(actor);
            verify(organizationMemberQueryService, never()).findPositionsByUserIds(any(), any());
        }
    }

    @Nested
    @DisplayName("Checking the owner of a risk")
    class EnsureOwnerIsMember {

        /**
         * Purpose:
         * Checks that an active member may own a risk.
         *
         * Bigger picture:
         * The owner approves the treatment and accepts the residual risk.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("An active member may own a risk")
        void activeMember_isAccepted() {
            // Arrange: the owner is an active member.
            UUID ownerId = UUID.randomUUID();
            OrganizationMember member = OrganizationMember.builder().user(User.builder().id(ownerId).build())
                    .status(OrganizationMemberStatus.ACTIVE).build();
            when(organizationMemberQueryService.findMember(organizationId, ownerId)).thenReturn(Optional.of(member));

            // Act and Assert: the owner passes.
            assertThatCode(() -> validator.ensureOwnerIsMember(organizationId, ownerId)).doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that an outsider or a disabled member fails with KAZ_VAL_100 naming the owner.
         *
         * Bigger picture:
         * A disabled membership counts as none, and an unknown user reads the same as an outsider.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("An outsider or a disabled member is refused as owner, naming the owner")
        void outsiderOrDisabled_isRefusedNamingTheOwner() {
            // Arrange: one user of no membership here, one disabled member.
            UUID outsiderId = UUID.randomUUID();
            UUID disabledId = UUID.randomUUID();
            OrganizationMember disabled = OrganizationMember.builder().user(User.builder().id(disabledId).build())
                    .status(OrganizationMemberStatus.DISABLED).build();
            when(organizationMemberQueryService.findMember(organizationId, outsiderId)).thenReturn(Optional.empty());
            when(organizationMemberQueryService.findMember(organizationId, disabledId))
                    .thenReturn(Optional.of(disabled));

            // Act and Assert: both are refused naming the owner.
            assertThatThrownBy(() -> validator.ensureOwnerIsMember(organizationId, outsiderId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_OWNER_NOT_MEMBER);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceRiskConstant.FIELD_OWNER_ID, outsiderId.toString()));
                    });
            assertThatThrownBy(() -> validator.ensureOwnerIsMember(organizationId, disabledId))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_OWNER_NOT_MEMBER));
        }

        /**
         * Purpose:
         * Checks that an agent with an active membership fails as owner with KAZ_VAL_100 naming it.
         *
         * Bigger picture:
         * The owner answers for the risk, which only a person can do.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("An agent is refused as owner, naming it, even with an active membership")
        void activeAgent_isRefusedNamingTheOwner() {
            // Arrange: the owner is an agent with an active membership.
            UUID agentId = UUID.randomUUID();
            OrganizationMember agent = OrganizationMember.builder()
                    .user(User.builder().id(agentId).kind(UserKind.AGENT).build())
                    .status(OrganizationMemberStatus.ACTIVE).build();
            when(organizationMemberQueryService.findMember(organizationId, agentId)).thenReturn(Optional.of(agent));

            // Act and Assert: the agent is refused naming the owner.
            assertThatThrownBy(() -> validator.ensureOwnerIsMember(organizationId, agentId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_OWNER_NOT_MEMBER);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceRiskConstant.FIELD_OWNER_ID, agentId.toString()));
                    });
        }
    }

    @Nested
    @DisplayName("Keeping internal auditors out of risk ownership")
    class EnsureOwnerIsNotInternalAuditor {

        /**
         * Purpose:
         * Checks that an owner without the internal auditor position passes.
         *
         * Bigger picture:
         * Every other position may own a risk, and so may a member without any.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("An owner who is no internal auditor, or holds no position, may own a risk")
        void ownerWithoutAuditorPosition_isAccepted() {
            // Arrange: the CISO and a member without positions.
            UUID cisoId = UUID.randomUUID();
            UUID plainId = UUID.randomUUID();
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId, List.of(cisoId)))
                    .thenReturn(Map.of(cisoId, List.of(OrganizationMemberPosition.CISO)));
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId, List.of(plainId)))
                    .thenReturn(Map.of());

            // Act and Assert: both pass.
            assertThatCode(() -> validator.ensureOwnerIsNotInternalAuditor(organizationId, cisoId))
                    .doesNotThrowAnyException();
            assertThatCode(() -> validator.ensureOwnerIsNotInternalAuditor(organizationId, plainId))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that an internal auditor fails as owner with KAZ_VAL_102 naming the owner.
         *
         * Bigger picture:
         * ISO/IEC 27001 9.2 asks that internal auditors are objective and impartial, so they own no risk they audit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-09
         * @updated 2026-12-09
         */
        @Test
        @DisplayName("An internal auditor is refused as owner, naming the owner, whatever other positions it holds")
        void internalAuditor_isRefusedNamingTheOwner() {
            // Arrange: the owner is the DPO and the internal auditor.
            UUID auditorId = UUID.randomUUID();
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId, List.of(auditorId)))
                    .thenReturn(Map.of(auditorId,
                            List.of(OrganizationMemberPosition.DPO, OrganizationMemberPosition.INTERNAL_AUDITOR)));

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureOwnerIsNotInternalAuditor(organizationId, auditorId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_OWNER_INTERNAL_AUDITOR);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceRiskConstant.FIELD_OWNER_ID, auditorId.toString()));
                    });
        }
    }

    /**
     * Purpose:
     * Groups the checks of the owner's approval: the version, the approver, the owner's independence and the next
     * review day.
     *
     * Bigger picture:
     * ISO/IEC 27001 6.1.3 f): only the risk owner approves the treatment plan and accepts the residual risk, so an
     * approval by anyone else, an administrator included, is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Nested
    @DisplayName("Checking the owner's approval of a risk")
    class EnsureApprovalIsValid {

        // The member who owns the risk.
        private final User owner = User.builder().id(UUID.randomUUID()).build();

        // The approved risk, stored at version 2 and owned by the owner.
        private final ComplianceRisk risk = ComplianceRisk.builder().id(riskId).version(2L).ownerId(owner.getId())
                .build();

        /**
         * Purpose:
         * Builds an approval at the given version with the given next review.
         *
         * Bigger picture:
         * The cases differ only in the version and the next review.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         * @param nextReviewOn the planned next review
         * @param version the version the approval is based on
         * @return the approval
         */
        private static ComplianceRiskApprovalCreateRequest anApproval(LocalDate nextReviewOn, long version) {
            return new ComplianceRiskApprovalCreateRequest(nextReviewOn, null, version);
        }

        /**
         * Purpose:
         * Gives the owner no position in the organization.
         *
         * Bigger picture:
         * An owner without the internal auditor position may approve.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        private void givenOwnerWithoutPositions() {
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId, List.of(owner.getId())))
                    .thenReturn(Map.of());
        }

        /**
         * Purpose:
         * Checks that the owner approves with a next review 24 months after today, and that the approval day is
         * today on the business calendar.
         *
         * Bigger picture:
         * The approval is dated on the Istanbul business day, not the UTC day of the server.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("The owner approves on the business day, with a next review up to 24 months later")
        void owner_approvesOnTheBusinessDay() {
            // Arrange: the owner holds no position.
            givenOwnerWithoutPositions();

            // Act: the owner approves with the latest allowed next review.
            LocalDate approvedOn = validator.ensureApprovalIsValid(organizationId, risk,
                    anApproval(TODAY.plusMonths(24), 2L), owner);

            // Assert: the approval day is the Istanbul day, one after the UTC day.
            assertThat(approvedOn).isEqualTo(TODAY).isNotEqualTo(UTC_DAY);
        }

        /**
         * Purpose:
         * Checks that a member who does not own the risk is refused with KAZ_SEC_015 naming only the risk, before
         * any position is looked up.
         *
         * Bigger picture:
         * The owner's approval is the control; an administrator cannot give it in the owner's place.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("A member who does not own the risk is refused with 403 naming the risk")
        void notTheOwner_isRefused() {
            // Arrange: another member of the organization.
            User admin = User.builder().id(UUID.randomUUID()).build();

            // Act and Assert: the approval is refused naming the risk, and no position is looked up.
            assertThatThrownBy(() -> validator.ensureApprovalIsValid(organizationId, risk,
                    anApproval(TODAY.plusMonths(12), 2L), admin))
                    .isInstanceOfSatisfying(ForbiddenException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.SEC_COMPLIANCE_RISK_NOT_OWNER);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceRiskConstant.FIELD_RISK_ID, riskId.toString()));
                    });
            verify(organizationMemberQueryService, never()).findPositionsByUserIds(any(), any());
        }

        /**
         * Purpose:
         * Checks that an approval based on an older version is refused with 409.
         *
         * Bigger picture:
         * The owner approves the assessment they read, never one changed since.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("An approval based on an older version is refused with 409")
        void staleVersion_isRefused() {
            // Arrange: the risk is at version 2 (see the fixture).

            // Act and Assert: an approval based on version 1 is refused.
            assertThatThrownBy(() -> validator.ensureApprovalIsValid(organizationId, risk,
                    anApproval(TODAY.plusMonths(12), 1L), owner))
                    .isInstanceOfSatisfying(ConflictException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED));
        }

        /**
         * Purpose:
         * Checks that an owner who became an internal auditor is refused with KAZ_VAL_102.
         *
         * Bigger picture:
         * ISO/IEC 27001 9.2: internal auditors stay impartial, so they approve no risk the audit covers.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("An owner who is an internal auditor is refused")
        void internalAuditorOwner_isRefused() {
            // Arrange: the owner holds the internal auditor position.
            when(organizationMemberQueryService.findPositionsByUserIds(organizationId, List.of(owner.getId())))
                    .thenReturn(Map.of(owner.getId(), List.of(OrganizationMemberPosition.INTERNAL_AUDITOR)));

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureApprovalIsValid(organizationId, risk,
                    anApproval(TODAY.plusMonths(12), 2L), owner))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_OWNER_INTERNAL_AUDITOR));
        }

        /**
         * Purpose:
         * Checks that a next review today, or one day past 24 months, is refused with KAZ_VAL_098 naming it.
         *
         * Bigger picture:
         * The approval is today's reassessment, so the next one lies after today and within two years.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-17
         * @updated 2026-12-17
         */
        @Test
        @DisplayName("A next review today, or one day past 24 months, is refused naming the next review")
        void nextReviewOutOfRange_isRefused() {
            // Arrange: the owner holds no position.
            givenOwnerWithoutPositions();
            LocalDate tooLate = TODAY.plusMonths(24).plusDays(1);

            // Act and Assert: a next review today is refused.
            assertThatThrownBy(() -> validator.ensureApprovalIsValid(organizationId, risk, anApproval(TODAY, 2L),
                    owner))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_NEXT_REVIEW_OUT_OF_RANGE);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceRiskConstant.FIELD_NEXT_REVIEW_ON, TODAY.toString()));
                    });
            // Act and Assert: a next review one day past 24 months is refused.
            assertThatThrownBy(() -> validator.ensureApprovalIsValid(organizationId, risk, anApproval(tooLate, 2L),
                    owner))
                    .isInstanceOfSatisfying(ValidationException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_NEXT_REVIEW_OUT_OF_RANGE));
        }
    }
}
