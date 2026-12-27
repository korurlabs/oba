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
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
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
 * Tests who may own a fact, until when it may hold, and when a version may be added to it.
 *
 * Bigger picture:
 * These checks keep a fact from having no person behind it, ending before it starts or having two open proposals.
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
}
