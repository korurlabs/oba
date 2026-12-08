package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDrillConstant;
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDrillObjective;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDrillRepository;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePlaybookRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins the checks of a drill write: the drill must belong to the organization, an update must be based on the stored
 * version, and the risk, playbook, objective controls, assignee and reviewer must all be usable in the organization.
 *
 * Bigger picture:
 * A drill that named a deleted risk, a foreign control, an agent that cannot be fired or a guest as reviewer would
 * produce runs nobody can execute or answer for.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Checking compliance drill writes")
class ComplianceDrillValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the drill reads.
    @Mock
    private ComplianceDrillRepository drillRepository;

    // Answers the risk reads.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Answers the playbook reads.
    @Mock
    private CompliancePlaybookRepository playbookRepository;

    // Answers the control reads.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Says whether an agent can be fired.
    @Mock
    private AgentRoutineService agentRoutineService;

    // Lists the active person members.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private ComplianceDrillValidator validator;

    @BeforeEach
    void setUp() {
        validator = new ComplianceDrillValidator(drillRepository, riskRepository, playbookRepository,
                controlRepository, agentRoutineService, organizationMemberQueryService, loggingService);
    }

    private static String codeOf(Throwable exception) {
        return ((ApplicationException) exception).getErrorCode();
    }

    @Nested
    @DisplayName("Finding the drill")
    class EnsureDrillExists {

        @Test
        @DisplayName("A drill of the organization is answered")
        void drillOfTheOrganization_isAnswered() {
            // Arrange: the drill is stored for the organization.
            UUID drillId = UUID.randomUUID();
            ComplianceDrill storedDrill = ComplianceDrill.builder().id(drillId).organizationId(organizationId).build();
            when(drillRepository.findByIdAndOrganizationId(drillId, organizationId))
                    .thenReturn(Optional.of(storedDrill));

            // Act: the drill is looked up.
            ComplianceDrill drill = validator.ensureDrillExists(organizationId, drillId);

            // Assert: the stored drill comes back.
            assertThat(drill).isSameAs(storedDrill);
        }

        @Test
        @DisplayName("A missing, deleted or foreign drill is refused as not found")
        void missingDrill_isRefusedAsNotFound() {
            // Arrange: no live drill of the organization has the ID.
            UUID drillId = UUID.randomUUID();
            when(drillRepository.findByIdAndOrganizationId(drillId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the lookup refuses with the drill code.
            assertThatThrownBy(() -> validator.ensureDrillExists(organizationId, drillId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertThat(codeOf(exception))
                            .isEqualTo(ExceptionDomainKazanError.NOT_COMPLIANCE_DRILL_FOUND.getCode()));
        }
    }

    @Nested
    @DisplayName("Checking the version")
    class EnsureVersion {

        @Test
        @DisplayName("The stored version lets the write through")
        void storedVersion_passes() {
            // Arrange: the drill is stored at version 3.
            ComplianceDrill drill = ComplianceDrill.builder().id(UUID.randomUUID()).version(3).build();

            // Act and Assert: version 3 passes.
            assertThatCode(() -> validator.ensureVersion(organizationId, drill, 3)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An older version is refused as a conflict naming the stored version")
        void olderVersion_isRefusedAsConflict() {
            // Arrange: the drill is stored at version 3 and the client read version 2.
            UUID drillId = UUID.randomUUID();
            ComplianceDrill drill = ComplianceDrill.builder().id(drillId).version(3).build();

            // Act and Assert: the write is refused with the version code and the stored version.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, drill, 2))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(codeOf(exception)).isEqualTo(
                                ExceptionDomainKazanError.STA_COMPLIANCE_DRILL_VERSION_OUTDATED.getCode());
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceDrillConstant.FIELD_DRILL_ID, drillId.toString(),
                                ComplianceDrillConstant.FIELD_VERSION, 3L));
                    });
        }
    }

    @Nested
    @DisplayName("Checking the risk")
    class EnsureRiskUsable {

        @Test
        @DisplayName("A live risk of the organization passes")
        void liveRisk_passes() {
            // Arrange: the risk is live in the organization.
            UUID riskId = UUID.randomUUID();
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId))
                    .thenReturn(Optional.of(ComplianceRisk.builder().id(riskId).build()));

            // Act and Assert: the risk passes.
            assertThatCode(() -> validator.ensureRiskUsable(organizationId, riskId)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A deleted or foreign risk is refused as invalid input")
        void unknownRisk_isRefused() {
            // Arrange: no live risk of the organization has the ID.
            UUID riskId = UUID.randomUUID();
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the write is refused with the drill risk code.
            assertThatThrownBy(() -> validator.ensureRiskUsable(organizationId, riskId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertThat(codeOf(exception)).isEqualTo(
                            ExceptionDomainKazanError.VAL_COMPLIANCE_DRILL_RISK_NOT_FOUND.getCode()));
        }
    }

    @Nested
    @DisplayName("Checking the playbook")
    class EnsurePlaybookUsable {

        @Test
        @DisplayName("A live playbook of the organization passes")
        void livePlaybook_passes() {
            // Arrange: the playbook is live in the organization.
            UUID playbookId = UUID.randomUUID();
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.of(CompliancePlaybook.builder().id(playbookId).build()));

            // Act and Assert: the playbook passes.
            assertThatCode(() -> validator.ensurePlaybookUsable(organizationId, playbookId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A deleted or foreign playbook is refused as invalid input, not as a missing drill")
        void unknownPlaybook_isRefused() {
            // Arrange: no live playbook of the organization has the ID.
            UUID playbookId = UUID.randomUUID();
            when(playbookRepository.findByIdAndOrganizationId(playbookId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the write is refused with the playbook code.
            assertThatThrownBy(() -> validator.ensurePlaybookUsable(organizationId, playbookId))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertThat(codeOf(exception)).isEqualTo(
                            ExceptionDomainKazanError.VAL_COMPLIANCE_PLAYBOOK_NOT_FOUND.getCode()));
        }
    }

    @Nested
    @DisplayName("Checking the objective controls")
    class EnsureObjectiveControlsExist {

        @Test
        @DisplayName("Objectives that all name controls of the organization pass, a shared control counted once")
        void knownControls_pass() {
            // Arrange: two objectives share one control of the organization.
            UUID controlId = UUID.randomUUID();
            List<ComplianceDrillObjective> objectives = List.of(new ComplianceDrillObjective("Restore", controlId),
                    new ComplianceDrillObjective("Verify", controlId));
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, Set.of(controlId)))
                    .thenReturn(List.of(ComplianceControl.builder().id(controlId).build()));

            // Act and Assert: the objectives pass.
            assertThatCode(() -> validator.ensureObjectiveControlsExist(organizationId, objectives))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An objective naming a control the organization lacks is refused, naming only that control")
        void unknownControl_isRefusedNamingIt() {
            // Arrange: one control is known and one is not.
            UUID knownControlId = UUID.randomUUID();
            UUID unknownControlId = UUID.randomUUID();
            List<ComplianceDrillObjective> objectives = List.of(
                    new ComplianceDrillObjective("Restore", knownControlId),
                    new ComplianceDrillObjective("Verify", unknownControlId));
            when(controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(ComplianceControl.builder().id(knownControlId).build()));

            // Act and Assert: the write is refused with the control code and names the unknown control.
            assertThatThrownBy(() -> validator.ensureObjectiveControlsExist(organizationId, objectives))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertThat(codeOf(exception)).isEqualTo(
                                ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND.getCode());
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceDrillConstant.FIELD_CONTROL_IDS, List.of(unknownControlId)));
                    });
        }
    }

    @Nested
    @DisplayName("Checking the assignee")
    class EnsureAssigneeFireable {

        @Test
        @DisplayName("An agent with a firing owner passes")
        void fireableAgent_passes() {
            // Arrange: the agent has an owner who answers for its runs.
            UUID assigneeId = UUID.randomUUID();
            when(agentRoutineService.findFiringOwner(organizationId, assigneeId))
                    .thenReturn(Optional.of(UUID.randomUUID()));

            // Act and Assert: the assignee passes.
            assertThatCode(() -> validator.ensureAssigneeFireable(organizationId, assigneeId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A person, a stopped agent or a stranger is refused as not fireable")
        void notFireable_isRefused() {
            // Arrange: the assignee cannot be fired.
            UUID assigneeId = UUID.randomUUID();
            when(agentRoutineService.findFiringOwner(organizationId, assigneeId)).thenReturn(Optional.empty());

            // Act and Assert: the write is refused with the assignee code and names the assignee.
            assertThatThrownBy(() -> validator.ensureAssigneeFireable(organizationId, assigneeId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertThat(codeOf(exception)).isEqualTo(
                                ExceptionDomainKazanError.VAL_COMPLIANCE_DRILL_ASSIGNEE_NOT_FIREABLE.getCode());
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceDrillConstant.FIELD_ASSIGNEE_ID, assigneeId));
                    });
        }
    }

    @Nested
    @DisplayName("Checking the reviewer")
    class EnsureReviewerActivePerson {

        // Every person role except a guest may review.
        private final Set<OrganizationMemberRole> reviewerRoles = Set.of(OrganizationMemberRole.OWNER,
                OrganizationMemberRole.ADMIN, OrganizationMemberRole.MEMBER);

        @Test
        @DisplayName("An active person member passes")
        void activePerson_passes() {
            // Arrange: the reviewer is among the active person members.
            UUID reviewerId = UUID.randomUUID();
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId, reviewerRoles))
                    .thenReturn(Set.of(reviewerId));

            // Act and Assert: the reviewer passes.
            assertThatCode(() -> validator.ensureReviewerActivePerson(organizationId, reviewerId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An agent, a guest or a former member is refused as not an active person")
        void notActivePerson_isRefused() {
            // Arrange: the reviewer is not among the active person members.
            UUID reviewerId = UUID.randomUUID();
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId, reviewerRoles))
                    .thenReturn(Set.of(UUID.randomUUID()));

            // Act and Assert: the write is refused with the reviewer code and names the reviewer.
            assertThatThrownBy(() -> validator.ensureReviewerActivePerson(organizationId, reviewerId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertThat(codeOf(exception)).isEqualTo(ExceptionDomainKazanError
                                .VAL_COMPLIANCE_DRILL_REVIEWER_NOT_ACTIVE_PERSON.getCode());
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceDrillConstant.FIELD_REVIEWER_ID, reviewerId));
                    });
        }
    }
}
