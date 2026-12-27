package com.korur.oba.apps.otak.fact.validator;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.exception.ExceptionDomainOtakError;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Tests who may own a fact, until when it may hold, when a version may be added to it, when one may be approved or
 * retired, and which one may be read.
 *
 * Bigger picture:
 * These checks keep a fact from having no person behind it, ending before it starts or having two open proposals, and
 * keep a decision from being taken twice or on a version of another organization. They also keep a reader from getting
 * a fact that is not approved, has ended or, for public content, is internal.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@ExtendWith(MockitoExtension.class)
class FactValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    // Half an hour before midnight in UTC, so today is 27 December.
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-27T23:30:00Z"), ZoneOffset.UTC);

    @Mock private FactRepository factRepository;
    @Mock private FactVersionRepository factVersionRepository;
    @Mock private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock private AgentValidator agentValidator;
    @Mock private AppAccessValidator appAccessValidator;
    @Mock private LoggingService loggingService;

    private FactValidator validator;

    @BeforeEach
    void setUp() {
        validator = new FactValidator(factRepository, factVersionRepository, organizationMemberQueryService,
                agentValidator, appAccessValidator, clock, loggingService);
    }

    @Nested
    @DisplayName("Checking the owner of a fact")
    class EnsureOwnerIsActivePersonWithAccess {

        private final UUID ownerUserId = UUID.randomUUID();

        // The owner is a member of the organization and an active person.
        private void anOwnerWhoIsAnActivePerson() {
            OrganizationMember member = new OrganizationMember();
            when(organizationMemberQueryService.findMember(organizationId, ownerUserId))
                    .thenReturn(Optional.of(member));
            when(agentValidator.isActivePersonMember(member)).thenReturn(true);
        }

        // No member at all, and a member who is an agent or not active.
        private static List<Optional<OrganizationMember>> noActivePerson() {
            return List.of(Optional.empty(), Optional.of(new OrganizationMember()));
        }

        @Test
        @DisplayName("An active person with access to Otak may own a fact")
        void activePersonWithAccess_passes() {
            // Arrange: the owner is an active person, and the access check refuses nobody.
            anOwnerWhoIsAnActivePerson();
            // Act and assert: the owner is accepted, after a check of Otak access in this organization.
            assertThatCode(() -> validator.ensureOwnerIsActivePersonWithAccess(organizationId, ownerUserId))
                    .doesNotThrowAnyException();
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.OTAK, List.of(ownerUserId));
        }

        @ParameterizedTest(name = "case {index}")
        @MethodSource("noActivePerson")
        @DisplayName("Someone who is no member, an agent or not active may not own a fact")
        void noActivePerson_isRefusedWithoutAnAccessCheck(Optional<OrganizationMember> member) {
            // Arrange: the organization has no such member, or one who is no active person.
            when(organizationMemberQueryService.findMember(organizationId, ownerUserId)).thenReturn(member);
            when(agentValidator.isActivePersonMember(member.orElse(null))).thenReturn(false);
            // Act and assert: the owner is refused, and app access is never looked up.
            assertThatThrownBy(() -> validator.ensureOwnerIsActivePersonWithAccess(organizationId, ownerUserId))
                    .isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.VAL_FACT_OWNER_NOT_ACTIVE_PERSON.getCode());
            verifyNoInteractions(appAccessValidator);
        }

        @Test
        @DisplayName("A person without access to Otak is refused with the answer of the access check")
        void personWithoutAccess_isRefusedByTheAccessCheck() {
            // Arrange: the owner is an active person whom the access check refuses.
            anOwnerWhoIsAnActivePerson();
            ValidationException refusal =
                    new ValidationException(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS);
            doThrow(refusal).when(appAccessValidator)
                    .ensureUsersHaveAppAccess(organizationId, App.OTAK, List.of(ownerUserId));
            // Act and assert: that same refusal reaches the caller.
            assertThatThrownBy(() -> validator.ensureOwnerIsActivePersonWithAccess(organizationId, ownerUserId))
                    .isSameAs(refusal);
        }
    }

    @Nested
    @DisplayName("Checking the end date of a fact")
    class EnsureEndDateNotPast {

        @Test
        @DisplayName("A fact may not have ended yesterday")
        void yesterday_isRefused() {
            // Arrange: the day before today in UTC.
            LocalDate yesterday = LocalDate.of(2026, 12, 26);
            // Act and assert: the date is refused as past.
            assertThatThrownBy(() -> validator.ensureEndDateNotPast(yesterday))
                    .isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.VAL_FACT_END_DATE_PAST.getCode());
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-12-27", "2026-12-28"})
        @DisplayName("A fact may end today or later")
        void todayOrTomorrow_passes(LocalDate endDate) {
            // Act and assert: the date is accepted.
            assertThatCode(() -> validator.ensureEndDateNotPast(endDate)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Locking the fact a version is added to")
    class EnsureFactForUpdate {

        @Test
        @DisplayName("The locked fact of the key is returned")
        void factExists_isReturnedLocked() {
            // Arrange: the organization has a fact with the key.
            Fact fact = new Fact();
            when(factRepository.findByOrganizationIdAndKeyForUpdate(organizationId, "SAMPLE-KEY"))
                    .thenReturn(Optional.of(fact));
            // Act and assert: the caller gets that fact.
            assertThat(validator.ensureFactForUpdate(organizationId, "SAMPLE-KEY")).isSameAs(fact);
        }

        @Test
        @DisplayName("A fact that is missing right after it was created is a server failure")
        void factMissing_isAnInternalError() {
            // Arrange: the organization has no fact with the key.
            when(factRepository.findByOrganizationIdAndKeyForUpdate(organizationId, "SAMPLE-KEY"))
                    .thenReturn(Optional.empty());
            // Act and assert: the failure is the server's, not the caller's.
            assertThatThrownBy(() -> validator.ensureFactForUpdate(organizationId, "SAMPLE-KEY"))
                    .isInstanceOf(InternalServerErrorException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionInternalError.UNREACHABLE_CODE_PATH.getCode());
        }
    }

    @Nested
    @DisplayName("Checking for a proposal that waits for a decision")
    class EnsureNoOpenProposal {

        private final UUID factId = UUID.randomUUID();

        @Test
        @DisplayName("A fact with an open proposal takes no second one")
        void openProposal_isRefused() {
            // Arrange: one version of the fact waits for a decision.
            when(factVersionRepository.findByFactIdAndOrganizationIdAndStatus(factId, organizationId,
                    FactStatus.PROPOSED)).thenReturn(Optional.of(new FactVersion()));
            // Act and assert: another proposal conflicts with it.
            assertThatThrownBy(() -> validator.ensureNoOpenProposal(organizationId, factId))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.STA_FACT_PROPOSAL_OPEN.getCode());
        }

        @Test
        @DisplayName("A fact without an open proposal takes one")
        void noOpenProposal_passes() {
            // Arrange: no version of the fact waits for a decision.
            when(factVersionRepository.findByFactIdAndOrganizationIdAndStatus(factId, organizationId,
                    FactStatus.PROPOSED)).thenReturn(Optional.empty());
            // Act and assert: a proposal may be added.
            assertThatCode(() -> validator.ensureNoOpenProposal(organizationId, factId)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Locking the fact of a version to decide on")
    class EnsureFactOfVersionForUpdate {

        private final UUID versionId = UUID.randomUUID();

        @Test
        @DisplayName("The locked fact of the version is returned")
        void versionExists_itsFactIsReturnedLocked() {
            // Arrange: the version belongs to a fact of the organization.
            Fact fact = new Fact();
            when(factRepository.findByVersionIdAndOrganizationIdForUpdate(versionId, organizationId))
                    .thenReturn(Optional.of(fact));
            // Act and assert: the caller gets that fact.
            assertThat(validator.ensureFactOfVersionForUpdate(organizationId, versionId)).isSameAs(fact);
        }

        @Test
        @DisplayName("A version the organization does not have is not found")
        void noFactOfTheVersion_isNotFound() {
            // Arrange: the organization has no fact with this version.
            when(factRepository.findByVersionIdAndOrganizationIdForUpdate(versionId, organizationId))
                    .thenReturn(Optional.empty());
            // Act and assert: the version is reported as not found.
            assertThatThrownBy(() -> validator.ensureFactOfVersionForUpdate(organizationId, versionId))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.NOT_FACT_VERSION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("Loading the version to decide on")
    class EnsureVersionExists {

        private final UUID versionId = UUID.randomUUID();

        @Test
        @DisplayName("A version of the organization is returned")
        void versionExists_isReturned() {
            // Arrange: the organization has the version.
            FactVersion version = new FactVersion();
            when(factVersionRepository.findByIdAndOrganizationId(versionId, organizationId))
                    .thenReturn(Optional.of(version));
            // Act and assert: the caller gets that version.
            assertThat(validator.ensureVersionExists(organizationId, versionId)).isSameAs(version);
        }

        @Test
        @DisplayName("A version the organization does not have is not found")
        void versionMissing_isNotFound() {
            // Arrange: the organization has no such version.
            when(factVersionRepository.findByIdAndOrganizationId(versionId, organizationId))
                    .thenReturn(Optional.empty());
            // Act and assert: the version is reported as not found.
            assertThatThrownBy(() -> validator.ensureVersionExists(organizationId, versionId))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.NOT_FACT_VERSION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("Checking that a version can be approved")
    class EnsureProposed {

        @Test
        @DisplayName("A proposed version can be approved")
        void proposed_passes() {
            // Arrange: the version waits for a decision.
            FactVersion version = FactVersion.builder().status(FactStatus.PROPOSED).build();
            // Act and assert: the version is accepted.
            assertThatCode(() -> validator.ensureProposed(version)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = FactStatus.class, names = {"APPROVED", "RETIRED"})
        @DisplayName("A version that is already approved or retired can not be approved")
        void approvedOrRetired_isRefused(FactStatus status) {
            // Arrange: the version was decided on before.
            FactVersion version = FactVersion.builder().status(status).build();
            // Act and assert: the approval conflicts with that decision.
            assertThatThrownBy(() -> validator.ensureProposed(version))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.STA_FACT_VERSION_NOT_PROPOSED.getCode());
        }
    }

    @Nested
    @DisplayName("Checking that a version can be retired")
    class EnsureNotRetired {

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = FactStatus.class, names = {"PROPOSED", "APPROVED"})
        @DisplayName("A proposed or approved version can be retired")
        void proposedOrApproved_passes(FactStatus status) {
            // Arrange: the version is not retired.
            FactVersion version = FactVersion.builder().status(status).build();
            // Act and assert: the version is accepted.
            assertThatCode(() -> validator.ensureNotRetired(version)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A retired version can not be retired again")
        void retired_isRefused() {
            // Arrange: the version is out of use.
            FactVersion version = FactVersion.builder().status(FactStatus.RETIRED).build();
            // Act and assert: retiring it again conflicts with that.
            assertThatThrownBy(() -> validator.ensureNotRetired(version))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.STA_FACT_VERSION_RETIRED.getCode());
        }
    }

    @Nested
    @DisplayName("Loading the fact to read")
    class EnsureFactExists {

        @Test
        @DisplayName("The fact of the key is returned")
        void factExists_isReturned() {
            // Arrange: the organization has a fact with the key.
            Fact fact = new Fact();
            when(factRepository.findByOrganizationIdAndKey(organizationId, "SAMPLE-KEY-A"))
                    .thenReturn(Optional.of(fact));
            // Act and assert: the caller gets that fact.
            assertThat(validator.ensureFactExists(organizationId, "SAMPLE-KEY-A")).isSameAs(fact);
        }

        @Test
        @DisplayName("A key the organization does not have is not found")
        void unknownKey_isNotFound() {
            // Arrange: the organization has no fact with the key.
            when(factRepository.findByOrganizationIdAndKey(organizationId, "SAMPLE-KEY-A"))
                    .thenReturn(Optional.empty());
            // Act and assert: the fact is reported as not found.
            assertThatThrownBy(() -> validator.ensureFactExists(organizationId, "SAMPLE-KEY-A"))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.NOT_FACT_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("Loading the valid version of a fact")
    class EnsureValidVersion {

        private final UUID factId = UUID.randomUUID();

        // The fact has an approved version that holds until the end date.
        private FactVersion anApprovedVersionUntil(LocalDate endDate) {
            FactVersion version = FactVersion.builder().status(FactStatus.APPROVED).endDate(endDate).build();
            when(factVersionRepository.findByFactIdAndOrganizationIdAndStatus(factId, organizationId,
                    FactStatus.APPROVED)).thenReturn(Optional.of(version));
            return version;
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-12-27", "2026-12-28"})
        @DisplayName("An approved version is valid up to and including its end date")
        void endsTodayOrTomorrow_isReturned(LocalDate endDate) {
            // Arrange: the approved version ends today in UTC, or a day later.
            FactVersion version = anApprovedVersionUntil(endDate);
            // Act and assert: the caller gets that version.
            assertThat(validator.ensureValidVersion(organizationId, factId)).isSameAs(version);
        }

        @Test
        @DisplayName("An approved version that ended yesterday is no longer valid")
        void endedYesterday_isNotFound() {
            // Arrange: the approved version ended the day before today in UTC.
            anApprovedVersionUntil(LocalDate.of(2026, 12, 26));
            // Act and assert: the fact is reported as having no valid version.
            assertThatThrownBy(() -> validator.ensureValidVersion(organizationId, factId))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND.getCode());
        }

        @Test
        @DisplayName("A fact without an approved version has no valid version")
        void noApprovedVersion_isNotFound() {
            // Arrange: no version of the fact is approved.
            when(factVersionRepository.findByFactIdAndOrganizationIdAndStatus(factId, organizationId,
                    FactStatus.APPROVED)).thenReturn(Optional.empty());
            // Act and assert: the fact is reported as having no valid version.
            assertThatThrownBy(() -> validator.ensureValidVersion(organizationId, factId))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("Checking that a version may be used in public content")
    class EnsurePublic {

        @Test
        @DisplayName("A public version may be used in public content")
        void publicVersion_passes() {
            // Arrange: the version may be shared with anyone.
            FactVersion version = FactVersion.builder().visibility(FactVisibility.PUBLIC).build();
            // Act and assert: the version is accepted.
            assertThatCode(() -> validator.ensurePublic(version)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An internal version gets the answer of a fact without a valid version")
        void internalVersion_isNotFound() {
            // Arrange: the version is for use inside the organization only.
            FactVersion version = FactVersion.builder().visibility(FactVisibility.INTERNAL).build();
            // Act and assert: the fact is reported as having no valid version.
            assertThatThrownBy(() -> validator.ensurePublic(version))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND.getCode());
        }
    }
}
