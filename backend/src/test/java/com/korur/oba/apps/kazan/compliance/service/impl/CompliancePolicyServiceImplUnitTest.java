package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyReviewRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapper;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePolicyValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins the policy writes: a new policy gets its number, key and both review dates before its first flush, an edit
 * keeps the last review and lets a new interval move the next one, a review moves both dates from today, every write
 * that names a version is refused when the policy changed since, and a delete is a soft delete.
 *
 * Bigger picture:
 * The policy register is what an organization presents for the ISO/IEC 27001 policy requirements, so a refused write
 * must not use up a number, the review dates must follow the interval, and a deleted policy stays in the database for
 * the records that cite it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing compliance policies")
class CompliancePolicyServiceImplUnitTest {

    // Late evening in UTC, when Istanbul is already on the next day, so a date taken in the wrong zone shows.
    private static final Instant NOW = Instant.parse("2026-12-08T23:30:00Z");

    // Today in UTC at that moment.
    private static final LocalDate TODAY = LocalDate.parse("2026-12-08");

    // The day the stored test policy was last reviewed.
    private static final LocalDate LAST_REVIEW = LocalDate.parse("2026-11-01");

    // The organization that owns the policies.
    private final UUID organizationId = UUID.randomUUID();

    // The admin who writes the policy.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // A control of the organization that the requests link.
    private final ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID())
            .organizationId(organizationId).number(1).key("KCTL-1").name("Access control").build();

    // Saves and soft deletes the policies.
    @Mock
    private CompliancePolicyRepository policyRepository;

    // Finds the policy, checks the version, the interval and the controls.
    @Mock
    private CompliancePolicyValidator policyValidator;

    // Builds the answer after the write.
    @Mock
    private CompliancePolicyQueryService policyQueryService;

    // Issues the next policy number.
    @Mock
    private ComplianceSettingService settingService;

    // Reads the policy key prefix.
    @Mock
    private ComplianceSettingQueryService settingQueryService;

    // Records each write.
    @Mock
    private LoggingService loggingService;

    // The service under test, built with the real generated mapper and the real mapper helper.
    private CompliancePolicyServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real policy mapper and mapper helper, a clock fixed at {@link #NOW} in the
     * Istanbul zone, and lets a save answer the policy it was given.
     *
     * Bigger picture:
     * The real mapper keeps the test honest about which request field lands on the policy, and the real helper about
     * which controls a write links. The clock's own zone is not UTC, so the tests prove the service asks for UTC.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @BeforeEach
    void setUp() {
        service = new CompliancePolicyServiceImpl(policyRepository, Mappers.getMapper(CompliancePolicyMapper.class),
                policyValidator, new CompliancePolicyMapperHelper(policyValidator, new ComplianceLinkSetReplacer()),
                policyQueryService, settingService, settingQueryService,
                Clock.fixed(NOW, ZoneId.of("Europe/Istanbul")), loggingService);
        lenient().when(policyRepository.saveAndFlush(any(CompliancePolicy.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * Purpose:
     * Builds a create request with a twelve-month interval, linked to the test control.
     *
     * Bigger picture:
     * Tests vary only the texts, the fields the cleaning rule reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param title the policy title as sent
     * @param ownerRole the owner role as sent
     * @param body the policy text as sent
     * @return the policy create request
     */
    private CompliancePolicyCreateRequest aCreateRequest(String title, String ownerRole, String body) {
        return new CompliancePolicyCreateRequest(title, ownerRole, 12, body, List.of(control.getId()));
    }

    /**
     * Purpose:
     * Builds an update request with new texts, the given interval and controls, based on the given version.
     *
     * Bigger picture:
     * An update carries the full control list, which replaces the stored links, and names the version it was edited
     * against.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param reviewIntervalMonths the new interval
     * @param controlIds the controls the policy must back after the update
     * @param version the policy version the edit is based on
     * @return the policy update request
     */
    private CompliancePolicyUpdateRequest anUpdateRequest(int reviewIntervalMonths, List<UUID> controlIds,
                                                          long version) {
        return new CompliancePolicyUpdateRequest("Access policy", "CTO", reviewIntervalMonths, "## New text",
                controlIds, version);
    }

    /**
     * Purpose:
     * Builds a stored policy KPOL-03 with a twelve-month interval, last reviewed on {@link #LAST_REVIEW}, version 2,
     * backing the given controls.
     *
     * Bigger picture:
     * Update, review and delete start from a policy that already exists, so it is in force and carries both dates.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param controls the controls the stored policy backs
     * @return the stored policy
     */
    private CompliancePolicy aStoredPolicy(ComplianceControl... controls) {
        return CompliancePolicy.builder().id(UUID.randomUUID()).organizationId(organizationId).number(3)
                .key("KPOL-03").title("Old title").ownerRole("CISO").body("## Old text").reviewIntervalMonths(12)
                .lastReviewedOn(LAST_REVIEW).nextReviewOn(LAST_REVIEW.plusMonths(12)).createdById(UUID.randomUUID())
                .version(2L).controls(new HashSet<>(Set.of(controls))).build();
    }

    /**
     * Purpose:
     * Captures the one policy handed to the save.
     *
     * Bigger picture:
     * The service builds or changes the entity itself, so the test reads it back from the save.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the saved policy
     */
    private CompliancePolicy theSavedPolicy() {
        ArgumentCaptor<CompliancePolicy> savedPolicy = ArgumentCaptor.forClass(CompliancePolicy.class);
        verify(policyRepository).saveAndFlush(savedPolicy.capture());
        return savedPolicy.getValue();
    }

    /**
     * Purpose:
     * Pins how {@link CompliancePolicyServiceImpl#createPolicy} records a new policy.
     *
     * Bigger picture:
     * A create is the only write that issues a number, so the order of the checks and the counter matters most here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Recording a new policy")
    class CreatePolicy {

        /**
         * Purpose:
         * Pins that a valid create checks the interval, then takes number 7 and key KPOL-07, links the control,
         * records the creator and starts the review cycle today, all before the flush.
         *
         * Bigger picture:
         * Key and review dates are required columns, so they must be set before the first flush, and the checks
         * come first so a refused policy takes no number.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A valid policy is checked first, then numbered and keyed before its first flush")
        void validRequest_checksTheIntervalAndIssuesTheKeyBeforeTheFlush() {
            // Arrange: the control belongs to the organization, the next policy number is 7 and the prefix is KPOL.
            when(policyValidator.ensureControlsExist(organizationId, List.of(control.getId())))
                    .thenReturn(List.of(control));
            when(settingService.nextPolicyNumber(organizationId)).thenReturn(7);
            when(settingQueryService.getPolicyKeyPrefix(organizationId)).thenReturn("KPOL");

            // Act: the admin records a policy.
            service.createPolicy(user, organizationId, aCreateRequest("Access policy", "CISO", "## Purpose"));

            // Assert
            // The policy is KPOL-07 of the organization, backs the control, created and edited by the admin.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getOrganizationId()).isEqualTo(organizationId);
            assertThat(policy.getNumber()).isEqualTo(7);
            assertThat(policy.getKey()).isEqualTo("KPOL-07");
            assertThat(policy.getControls()).containsExactly(control);
            assertThat(policy.getCreatedById()).isEqualTo(user.getId());
            assertThat(policy.getUpdatedById()).isEqualTo(user.getId());
            // The interval check ran before the number was issued, the policy was saved and answered.
            InOrder writeOrder = inOrder(policyValidator, settingService, policyRepository, policyQueryService);
            writeOrder.verify(policyValidator).ensureReviewIntervalInRange(12);
            writeOrder.verify(settingService).nextPolicyNumber(organizationId);
            writeOrder.verify(policyRepository).saveAndFlush(policy);
            writeOrder.verify(policyQueryService).toDetailResponse(organizationId, policy);
        }

        /**
         * Purpose:
         * Pins that a new policy counts as reviewed today in UTC and is next due one interval later.
         *
         * Bigger picture:
         * A policy is in force from its creation, and the review-due list compares against the UTC day; the clock
         * of the test is already on the next day in Istanbul.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A new policy is last reviewed today in UTC and next due one interval later")
        void newPolicy_isReviewedTodayInUtcAndDueOneIntervalLater() {
            // Arrange: the control belongs to the organization and the prefix is KPOL.
            when(policyValidator.ensureControlsExist(organizationId, List.of(control.getId())))
                    .thenReturn(List.of(control));
            when(settingQueryService.getPolicyKeyPrefix(organizationId)).thenReturn("KPOL");

            // Act: the admin records a policy reviewed every twelve months.
            service.createPolicy(user, organizationId, aCreateRequest("Access policy", "CISO", "## Purpose"));

            // Assert: the last review is today in UTC and the next one twelve months later.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getLastReviewedOn()).isEqualTo(TODAY);
            assertThat(policy.getNextReviewOn()).isEqualTo(LocalDate.parse("2027-12-08"));
        }

        /**
         * Purpose:
         * Pins that a control outside the organization refuses the create before a number is issued.
         *
         * Bigger picture:
         * A policy never backs another organization's control, and a gap in the numbers would look like a deleted
         * policy in an audit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A control outside the organization is refused before a number is issued")
        void foreignControl_isRefusedBeforeANumberIsIssued() {
            // Arrange: the control is no control of the organization.
            when(policyValidator.ensureControlsExist(organizationId, List.of(control.getId()))).thenThrow(
                    new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND, Map.of()));

            // Act and Assert: the create is refused as invalid.
            assertThatThrownBy(() -> service.createPolicy(user, organizationId,
                    aCreateRequest("Access policy", "CISO", "## Purpose"))).isInstanceOf(ValidationException.class);

            // Assert: no number was issued and nothing was saved.
            verify(settingService, never()).nextPolicyNumber(organizationId);
            verify(policyRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that an interval outside the allowed months refuses the create before a number is issued.
         *
         * Bigger picture:
         * The next review is derived from the interval, so a bad one must never reach a stored policy.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An interval outside the allowed months is refused before a number is issued")
        void intervalOutOfRange_isRefusedBeforeANumberIsIssued() {
            // Arrange: the interval check refuses a policy reviewed every forty months.
            doThrow(new ValidationException(
                    ExceptionDomainKazanError.VAL_COMPLIANCE_POLICY_REVIEW_INTERVAL_OUT_OF_RANGE, Map.of()))
                    .when(policyValidator).ensureReviewIntervalInRange(40);

            // Act and Assert: the create is refused as invalid.
            assertThatThrownBy(() -> service.createPolicy(user, organizationId,
                    new CompliancePolicyCreateRequest("Access policy", "CISO", 40, "## Purpose", List.of())))
                    .isInstanceOf(ValidationException.class);

            // Assert: no number was issued and nothing was saved.
            verify(settingService, never()).nextPolicyNumber(organizationId);
            verify(policyRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that a create strips the title and the owner role and keeps the text as sent.
         *
         * Bigger picture:
         * The register shows and filters by title and owner role, so stray whitespace must not reach them; the
         * Markdown text keeps its whitespace.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("Title and owner role are stripped, the policy text is kept as sent")
        void paddedTexts_stripsTitleAndOwnerRoleAndKeepsTheText() {
            // Arrange: the control belongs to the organization and the prefix is KPOL.
            when(policyValidator.ensureControlsExist(organizationId, List.of(control.getId())))
                    .thenReturn(List.of(control));
            when(settingQueryService.getPolicyKeyPrefix(organizationId)).thenReturn("KPOL");

            // Act: the admin records a policy with padded texts.
            service.createPolicy(user, organizationId, aCreateRequest("  Access policy  ", "  CISO ", "  ## Purpose\n"));

            // Assert: title and owner role are stripped, the text is stored exactly as sent.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getTitle()).isEqualTo("Access policy");
            assertThat(policy.getOwnerRole()).isEqualTo("CISO");
            assertThat(policy.getBody()).isEqualTo("  ## Purpose\n");
        }
    }

    /**
     * Purpose:
     * Pins how {@link CompliancePolicyServiceImpl#updatePolicy} edits a policy.
     *
     * Bigger picture:
     * An edit overwrites the text and replaces the controls, but it is no review, so only the interval may move the
     * next review.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Editing a policy")
    class UpdatePolicy {

        /**
         * Purpose:
         * Pins that an edit overwrites the fields and the text, records the editor and keeps key, number and
         * creator.
         *
         * Bigger picture:
         * The policy text is overwritten in place; number and key identify the policy in audit records.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An edit overwrites the fields and text and keeps the key, the number and the creator")
        void edit_overwritesTheFieldsAndKeepsTheIdentity() {
            // Arrange: the stored policy KPOL-03 is the one the admin read.
            CompliancePolicy storedPolicy = aStoredPolicy();
            UUID creator = storedPolicy.getCreatedById();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);

            // Act: the admin saves a new title, owner and text.
            service.updatePolicy(user, organizationId, storedPolicy.getId(), anUpdateRequest(12, List.of(), 2L));

            // Assert: the new fields are stored, identity and creator stay, and the admin is the last editor.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getTitle()).isEqualTo("Access policy");
            assertThat(policy.getOwnerRole()).isEqualTo("CTO");
            assertThat(policy.getBody()).isEqualTo("## New text");
            assertThat(policy.getKey()).isEqualTo("KPOL-03");
            assertThat(policy.getNumber()).isEqualTo(3);
            assertThat(policy.getCreatedById()).isEqualTo(creator);
            assertThat(policy.getUpdatedById()).isEqualTo(user.getId());
            verify(policyValidator).ensureVersion(organizationId, storedPolicy, 2L);
        }

        /**
         * Purpose:
         * Pins that a new interval moves the next review from the stored last review, which stays.
         *
         * Bigger picture:
         * An edit is no review, so the last review date must not move; a shorter interval brings the next review
         * forward at once.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A new interval moves the next review from the last review, which stays")
        void newInterval_movesTheNextReviewFromTheLastReview() {
            // Arrange: the stored policy was last reviewed on 1 November 2026 with a twelve-month interval.
            CompliancePolicy storedPolicy = aStoredPolicy();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);

            // Act: the admin changes the interval to six months.
            service.updatePolicy(user, organizationId, storedPolicy.getId(), anUpdateRequest(6, List.of(), 2L));

            // Assert: the last review stays and the next review is six months after it.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getLastReviewedOn()).isEqualTo(LAST_REVIEW);
            assertThat(policy.getNextReviewOn()).isEqualTo(LocalDate.parse("2027-05-01"));
            verify(policyValidator).ensureReviewIntervalInRange(6);
        }

        /**
         * Purpose:
         * Pins that the control list of an edit replaces the stored controls.
         *
         * Bigger picture:
         * The list is a full set, not a delta, so a control missing from it is unlinked.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("The controls of an edit replace the stored controls")
        void newControlList_replacesTheStoredControls() {
            // Arrange: the stored policy backs one control; the edit names another control of the organization.
            ComplianceControl otherControl = ComplianceControl.builder().id(UUID.randomUUID())
                    .organizationId(organizationId).number(2).key("KCTL-2").name("Backup").build();
            CompliancePolicy storedPolicy = aStoredPolicy(control);
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);
            when(policyValidator.ensureControlsExist(organizationId, List.of(otherControl.getId())))
                    .thenReturn(List.of(otherControl));

            // Act: the admin saves the policy with only the other control.
            service.updatePolicy(user, organizationId, storedPolicy.getId(),
                    anUpdateRequest(12, List.of(otherControl.getId()), 2L));

            // Assert: the policy backs only the other control.
            assertThat(theSavedPolicy().getControls()).containsExactly(otherControl);
        }

        /**
         * Purpose:
         * Pins that an edit based on an older version is refused before anything on the policy changes.
         *
         * Bigger picture:
         * Two admins may edit the same policy; the later save must not overwrite the earlier one unseen.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An edit based on an older version is refused and nothing changes")
        void staleVersion_isRefusedAndNothingChanges() {
            // Arrange: the policy changed since the admin read version 1.
            CompliancePolicy storedPolicy = aStoredPolicy();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_VERSION_OUTDATED, Map.of()))
                    .when(policyValidator).ensureVersion(organizationId, storedPolicy, 1L);

            // Act and Assert: the edit is refused as a conflict.
            assertThatThrownBy(() -> service.updatePolicy(user, organizationId, storedPolicy.getId(),
                    anUpdateRequest(6, List.of(), 1L))).isInstanceOf(ConflictException.class);

            // Assert: the text is untouched and nothing was saved.
            assertThat(storedPolicy.getBody()).isEqualTo("## Old text");
            verify(policyRepository, never()).saveAndFlush(any());
        }
    }

    /**
     * Purpose:
     * Pins how {@link CompliancePolicyServiceImpl#reviewPolicy} records a review.
     *
     * Bigger picture:
     * A review is the planned check of a policy; it moves both dates and nothing else.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Marking a policy reviewed")
    class ReviewPolicy {

        /**
         * Purpose:
         * Pins that a review sets the last review to today in UTC and the next review one interval later, and
         * leaves the text and controls alone.
         *
         * Bigger picture:
         * The review takes the policy off the review-due list until its next planned review.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A review moves the last review to today and the next review one interval later")
        void review_movesBothDatesFromToday() {
            // Arrange: the stored policy, last reviewed on 1 November 2026, backs one control.
            CompliancePolicy storedPolicy = aStoredPolicy(control);
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);

            // Act: the admin marks the policy reviewed.
            service.reviewPolicy(user, organizationId, storedPolicy.getId(), new CompliancePolicyReviewRequest(2L));

            // Assert: both dates moved, the reviewer is the last editor, and text and controls stay.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getLastReviewedOn()).isEqualTo(TODAY);
            assertThat(policy.getNextReviewOn()).isEqualTo(LocalDate.parse("2027-12-08"));
            assertThat(policy.getUpdatedById()).isEqualTo(user.getId());
            assertThat(policy.getBody()).isEqualTo("## Old text");
            assertThat(policy.getControls()).containsExactly(control);
        }

        /**
         * Purpose:
         * Pins that a review based on an older version is refused and the dates stay.
         *
         * Bigger picture:
         * A review confirms the text the reviewer read, never one changed after that.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A review based on an older version is refused and the dates stay")
        void staleVersion_isRefusedAndTheDatesStay() {
            // Arrange: the policy changed since the reviewer read version 1.
            CompliancePolicy storedPolicy = aStoredPolicy();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_VERSION_OUTDATED, Map.of()))
                    .when(policyValidator).ensureVersion(organizationId, storedPolicy, 1L);

            // Act and Assert: the review is refused as a conflict.
            assertThatThrownBy(() -> service.reviewPolicy(user, organizationId, storedPolicy.getId(),
                    new CompliancePolicyReviewRequest(1L))).isInstanceOf(ConflictException.class);

            // Assert: the last review did not move and nothing was saved.
            assertThat(storedPolicy.getLastReviewedOn()).isEqualTo(LAST_REVIEW);
            verify(policyRepository, never()).saveAndFlush(any());
        }
    }

    /**
     * Purpose:
     * Pins how {@link CompliancePolicyServiceImpl#deletePolicy} removes a policy.
     *
     * Bigger picture:
     * A policy no longer in force is soft deleted, so its row and links stay for the records that cite it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Deleting a policy")
    class DeletePolicy {

        /**
         * Purpose:
         * Pins that a delete marks only the policy deleted, without a JPA delete of its links.
         *
         * Bigger picture:
         * A JPA delete would also remove the join rows the policy owns.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A delete marks only the policy deleted and keeps its links")
        void delete_softDeletesOnlyThePolicy() {
            // Arrange: the policy exists in the organization.
            CompliancePolicy storedPolicy = aStoredPolicy(control);
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);

            // Act: the admin deletes the policy.
            service.deletePolicy(user, organizationId, storedPolicy.getId());

            // Assert: only the policy row was marked deleted; no entity delete ran.
            verify(policyRepository).deleteByIdWithoutRelations(storedPolicy.getId());
            verify(policyRepository, never()).delete(any(CompliancePolicy.class));
        }

        /**
         * Purpose:
         * Pins that a policy the organization does not have is refused and nothing is deleted.
         *
         * Bigger picture:
         * Another organization's policy reads as missing, so a delete can never reach it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A policy the organization does not have is refused and nothing is deleted")
        void unknownPolicy_isRefusedAndNothingIsDeleted() {
            // Arrange: the organization has no policy with this ID.
            UUID unknownPolicy = UUID.randomUUID();
            when(policyValidator.ensurePolicyExists(organizationId, unknownPolicy)).thenThrow(
                    new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_POLICY_FOUND, Map.of()));

            // Act and Assert: the delete is refused as not found.
            assertThatThrownBy(() -> service.deletePolicy(user, organizationId, unknownPolicy))
                    .isInstanceOf(NotFoundException.class);

            // Assert: nothing was deleted.
            verify(policyRepository, never()).deleteByIdWithoutRelations(any());
        }
    }
}
