package com.korur.oba.apps.kaya.duty.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.dto.request.DutyCreateRequest;
import com.korur.oba.apps.kaya.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.dto.response.embedded.DutyReferenceResponse;
import com.korur.oba.apps.kaya.duty.enums.DutyStatus;
import com.korur.oba.apps.kaya.duty.repository.DutyRepository;
import com.korur.oba.apps.kaya.duty.service.DutyService;
import com.korur.oba.apps.kaya.duty.support.DutyFixture;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Proves creating and changing a duty against the real schema: what is stored and answered, that an agent creates none,
 * and that no change is overwritten.
 *
 * Bigger picture:
 * The id, the times and the version of a duty come from the real write, so no mock can show them. The duties that exist
 * before a test acts are stored with plain SQL, which skips the checks of the create, and every test reads only the
 * rows of its own organization.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
@DisplayName("Creating and changing duties, against the database")
class DutyServiceIT extends AbstractAgentIT {

    @Autowired
    private DutyService dutyService;

    @Autowired
    private DutyRepository dutyRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Tenant tenant;
    private UUID organizationId;
    private User admin;
    private User person;
    private UUID agentUserId;
    private UUID dutyId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        admin = tenant.admin().getUser();
        // The fixture makes this person the named person and the approver.
        person = tenant.member().getUser();
        agentUserId = anAgentWithKaya(tenant, uniqueAgentName());
        dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, person.getId());
    }

    private UUID anAgentWithKaya(Tenant organization, String name) {
        return UUID.fromString(createAgent(organization, name, AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAYA"));
    }

    // A change of only the name, based on the version the duty is stored with first.
    private DutyUpdateRequest aChangeOfTheNameTo(String name) {
        UUID repositoryId = jdbcTemplate.queryForObject("SELECT repository_id FROM kaya.duties WHERE id = ?",
                UUID.class, dutyId);
        return new DutyUpdateRequest(name, "Sample goal", DutyFixture.WORKFLOW_NAME, DutyFixture.MAX_RUNS_PER_DAY,
                agentUserId, person.getId(), repositoryId, "06:30", 0);
    }

    // What another person's save leaves behind: a new name and the next version.
    private void saveAnotherChange() {
        jdbcTemplate.update("UPDATE kaya.duties SET name = 'First change', version = version + 1 WHERE id = ?", dutyId);
    }

    // Every column of the stored duty as one text, so any changed value shows.
    private String storedRowOf(UUID id) {
        return jdbcTemplate.queryForObject("SELECT d::text FROM kaya.duties d WHERE d.id = ?", String.class, id);
    }

    @Nested
    @DisplayName("Creating a duty of the organization")
    class CreateDuty {

        // A valid new duty of the given agent, naming the member, in the given repository.
        private DutyCreateRequest aNewDutyFor(UUID dutyAgentUserId, UUID repositoryId) {
            return new DutyCreateRequest("New duty", "New goal", "new-workflow", 3, dutyAgentUserId, person.getId(),
                    repositoryId, "23:45");
        }

        @Test
        @DisplayName("A new duty is stored stopped at version 0, approved by its creator, and answered as stored")
        void validRequest_isStoredStoppedAndAnsweredAsStored() {
            // Arrange: the organization has an agent with a known name and a repository for the new duty.
            String dutyAgentName = uniqueAgentName();
            UUID dutyAgentUserId = anAgentWithKaya(tenant, dutyAgentName);
            UUID repositoryId = DutyFixture.insertRepository(jdbcTemplate, organizationId);
            DutyCreateRequest request = aNewDutyFor(dutyAgentUserId, repositoryId);

            // Act: the admin creates the duty.
            DutyDetailResponse dutyDetail = dutyService.createDuty(admin, organizationId, request);

            // Assert
            // The answer holds the chosen values, version 0, the status STOPPED and the admin as approver.
            assertThat(dutyDetail).usingRecursiveComparison().ignoringFields("id", "createdAt", "updatedAt")
                    .isEqualTo(DutyDetailResponse.builder().name("New duty").goal("New goal")
                            .workflowName("new-workflow").maxRunsPerDay(3).version(0).status(DutyStatus.STOPPED)
                            .agent(new DutyReferenceResponse(dutyAgentUserId, dutyAgentName))
                            .namedUser(new DutyReferenceResponse(person.getId(), person.getEmail()))
                            .approver(new DutyReferenceResponse(admin.getId(), admin.getEmail()))
                            .repository(new DutyReferenceResponse(repositoryId, "repository"))
                            .startTime(LocalTime.of(23, 45)).build());
            // The row of the answered id belongs to the organization of the request and holds the same values.
            Map<String, Object> storedDuty = jdbcTemplate.queryForMap("""
                    SELECT name, goal, workflow_name, max_runs_per_day, version, status::text AS status, agent_user_id,
                           named_user_id, approver_user_id, repository_id, start_time::text AS start_time
                    FROM kaya.duties WHERE id = ? AND organization_id = ?
                    """, dutyDetail.id(), organizationId);
            assertThat(storedDuty.values()).containsExactly("New duty", "New goal", "new-workflow", 3, 0L, "STOPPED",
                    dutyAgentUserId, person.getId(), admin.getId(), repositoryId, "23:45:00");
            // The answered times are the stored ones; the database keeps moments to the microsecond.
            assertThat(dutyDetail.createdAt()).isCloseTo(jdbcTemplate.queryForObject(
                    "SELECT created_at FROM kaya.duties WHERE id = ?", Timestamp.class, dutyDetail.id()).toInstant(),
                    within(1, ChronoUnit.MICROS));
            assertThat(dutyDetail.updatedAt()).isCloseTo(jdbcTemplate.queryForObject(
                    "SELECT updated_at FROM kaya.duties WHERE id = ?", Timestamp.class, dutyDetail.id()).toInstant(),
                    within(1, ChronoUnit.MICROS));
        }

        @Test
        @DisplayName("An agent creates no duty, even with an admin membership")
        void agentHoldingAdmin_isRefusedAndAddsNoRow() {
            // Arrange
            // The agent's membership is raised to admin, so only its being an agent speaks against it.
            jdbcTemplate.update("UPDATE shrine.organization_members SET role = "
                    + "'ADMIN'::shrine_organization_member_role_enum WHERE user_id = ?", agentUserId);
            User agent = userRepository.findById(agentUserId).orElseThrow();
            // The request itself is valid.
            DutyCreateRequest request = aNewDutyFor(agentUserId,
                    DutyFixture.insertRepository(jdbcTemplate, organizationId));
            long dutiesBefore = count("SELECT count(*) FROM kaya.duties WHERE organization_id = ?", organizationId);

            // Act and Assert: the agent is refused the action of managing duties.
            assertThatThrownBy(() -> dutyService.createDuty(agent, organizationId, request))
                    .isInstanceOf(ForbiddenException.class).hasFieldOrPropertyWithValue("errorCode", "AGT_SEC_002")
                    .hasFieldOrPropertyWithValue("errorValues",
                            Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_KAYA_DUTY_MANAGE));
            // The organization has the duties it had before.
            assertThat(count("SELECT count(*) FROM kaya.duties WHERE organization_id = ?", organizationId))
                    .isEqualTo(dutiesBefore);
        }
    }

    @Nested
    @DisplayName("Changing one duty of the organization")
    class UpdateDuty {

        @Test
        @DisplayName("An admin changes every field; the answer has the next version and agrees with the stored row")
        void changeOfEveryField_isStoredAndAnsweredWithTheNextVersion() {
            // Arrange
            // The duty is active, which the change must keep.
            jdbcTemplate.update("UPDATE kaya.duties SET status = 'ACTIVE'::kaya_duty_status_enum WHERE id = ?", dutyId);
            // The organization has another agent, person and repository to change to.
            String newAgentName = uniqueAgentName();
            UUID newAgentUserId = anAgentWithKaya(tenant, newAgentName);
            User newPerson = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.MEMBER)
                    .getUser();
            UUID newRepositoryId = DutyFixture.insertRepository(jdbcTemplate, organizationId);
            DutyUpdateRequest change = new DutyUpdateRequest(" Changed duty ", "Changed\ngoal", "changed-workflow", 7,
                    newAgentUserId, newPerson.getId(), newRepositoryId, "23:45", 0);

            // Act: the admin changes the duty.
            DutyDetailResponse dutyDetail = dutyService.updateDuty(admin, organizationId, dutyId, change);

            // Assert
            // The answer holds the new values, the next version, the admin as approver and the old status.
            assertThat(dutyDetail).usingRecursiveComparison().ignoringFields("createdAt", "updatedAt")
                    .isEqualTo(DutyDetailResponse.builder().id(dutyId).name("Changed duty").goal("Changed\ngoal")
                            .workflowName("changed-workflow").maxRunsPerDay(7).version(1).status(DutyStatus.ACTIVE)
                            .agent(new DutyReferenceResponse(newAgentUserId, newAgentName))
                            .namedUser(new DutyReferenceResponse(newPerson.getId(), newPerson.getEmail()))
                            .approver(new DutyReferenceResponse(admin.getId(), admin.getEmail()))
                            .repository(new DutyReferenceResponse(newRepositoryId, "repository"))
                            .startTime(LocalTime.of(23, 45)).build());
            // The stored row holds the same values.
            Map<String, Object> storedDuty = jdbcTemplate.queryForMap("""
                    SELECT name, goal, workflow_name, max_runs_per_day, version, status::text AS status, agent_user_id,
                           named_user_id, approver_user_id, repository_id, start_time::text AS start_time
                    FROM kaya.duties WHERE id = ? AND organization_id = ?
                    """, dutyId, organizationId);
            assertThat(storedDuty.values()).containsExactly("Changed duty", "Changed\ngoal", "changed-workflow", 7, 1L,
                    "ACTIVE", newAgentUserId, newPerson.getId(), admin.getId(), newRepositoryId, "23:45:00");
            // The answered time of the change is the stored one; the database keeps moments to the microsecond.
            assertThat(dutyDetail.updatedAt()).isCloseTo(jdbcTemplate.queryForObject(
                    "SELECT updated_at FROM kaya.duties WHERE id = ?", Timestamp.class, dutyId).toInstant(),
                    within(1, ChronoUnit.MICROS));
        }

        @Test
        @DisplayName("A change based on an older version is refused and leaves the duty as it was")
        void olderVersion_isRefusedAndLeavesTheRow() {
            // Arrange: someone saved the duty after this admin read it.
            DutyUpdateRequest change = aChangeOfTheNameTo("Second change");
            saveAnotherChange();
            String storedRow = storedRowOf(dutyId);

            // Act and Assert: the change is refused, and no column of the duty changed.
            assertThatThrownBy(() -> dutyService.updateDuty(admin, organizationId, dutyId, change))
                    .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_002");
            assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
        }

        @Test
        @DisplayName("A duty of another organization is not found and stays as it was")
        void dutyOfAnotherOrganization_isNotFoundAndLeavesTheRow() {
            // Arrange: another organization has a duty.
            Tenant other = newTenant();
            UUID foreignDutyId = DutyFixture.insertDuty(jdbcTemplate, other.organization().getId(),
                    anAgentWithKaya(other, uniqueAgentName()), other.member().getUser().getId());
            String storedRow = storedRowOf(foreignDutyId);
            DutyUpdateRequest change = aChangeOfTheNameTo("Changed duty");

            // Act and Assert: an admin of this organization is refused, and no column of that duty changed.
            assertThatThrownBy(() -> dutyService.updateDuty(admin, organizationId, foreignDutyId, change))
                    .isInstanceOf(NotFoundException.class).hasFieldOrPropertyWithValue("errorCode", "KAY_DTY_001");
            assertThat(storedRowOf(foreignDutyId)).isEqualTo(storedRow);
        }

        @Test
        @DisplayName("Of two simultaneous changes the second one saved fails, and the first one stays")
        void changeSavedBetweenReadAndWrite_failsAndKeepsTheFirstChange() {
            // Arrange: a transaction for this change, and an independent one for the change that is saved first.
            DutyUpdateRequest change = aChangeOfTheNameTo("Second change");
            TransactionTemplate ownTransaction = new TransactionTemplate(transactionManager);
            TransactionTemplate otherTransaction = new TransactionTemplate(transactionManager);
            otherTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

            // Act and Assert: the duty read first is still held at version 0 when the service runs, so its version
            // check passes and only the write finds the row changed.
            assertThatThrownBy(() -> ownTransaction.executeWithoutResult((TransactionStatus own) -> {
                assertThat(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).isPresent();
                otherTransaction.executeWithoutResult((TransactionStatus other) -> saveAnotherChange());
                dutyService.updateDuty(admin, organizationId, dutyId, change);
            })).isInstanceOf(OptimisticLockingFailureException.class);
            // The first change is stored, with the approver it had.
            assertThat(jdbcTemplate.queryForMap("SELECT name, version, approver_user_id FROM kaya.duties WHERE id = ?",
                    dutyId).values()).containsExactly("First change", 1L, person.getId());
        }

        @Test
        @DisplayName("A save that changes nothing by the person who is already the approver keeps the version")
        void unchangedSaveByTheApprover_keepsTheRow() {
            // Arrange: the change repeats what is stored.
            DutyUpdateRequest change = aChangeOfTheNameTo("Sample duty");
            String storedRow = storedRowOf(dutyId);

            // Act: the approver saves it.
            DutyDetailResponse dutyDetail = dutyService.updateDuty(person, organizationId, dutyId, change);

            // Assert: the version is the old one, and no column changed, the time of the last change included.
            assertThat(dutyDetail.version()).isZero();
            assertThat(storedRowOf(dutyId)).isEqualTo(storedRow);
        }
    }
}
