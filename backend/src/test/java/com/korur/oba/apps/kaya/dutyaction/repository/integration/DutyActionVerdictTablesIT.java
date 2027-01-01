package com.korur.oba.apps.kaya.dutyaction.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.duty.support.DutyFixture;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionVerdictRepository;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;
import com.korur.oba.apps.kaya.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves that the verdict entity maps onto the migrated PostgreSQL schema, that a stored verdict is never changed by
 * the application, that a verdict is found only within its organization, and that the database refuses a verdict that
 * breaks its rules, a second verdict on a proposal and a delete that would erase a verdict.
 *
 * Bigger picture:
 * Every step commits, so a read comes from the database and not from the persistence context that wrote it. The
 * refusals use plain SQL, so no application code can hide a gap in the schema.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
class DutyActionVerdictTablesIT extends ObaIntegrationTest {

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private DutyActionVerdictRepository dutyActionVerdictRepository;

    private TransactionTemplate transaction;
    private UUID organizationId;
    private UUID reviewerId;
    private UUID proposalId;
    private UUID dutyId;
    private UUID runId;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        organizationId = createOrganization().getId();
        reviewerId = createUser().getId();
        UUID agentUserId = createUser().getId();
        UUID personId = createUser().getId();
        dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
        runId = DutyFixture.insertRun(jdbcTemplate, organizationId, dutyId, agentUserId, personId,
                AgentRunState.QUEUED);
        proposalId = DutyActionProposalFixture.insertProposal(jdbcTemplate,
                DutyActionProposalFixture.sampleColumns(organizationId, dutyId, runId));
    }

    // Stores a second proposal of the run, for another action of the duty.
    private UUID insertOtherProposal() {
        Map<String, Object> columns = DutyActionProposalFixture.sampleColumns(organizationId, dutyId, runId);
        columns.put("fingerprint", "other-fingerprint");
        return DutyActionProposalFixture.insertProposal(jdbcTemplate, columns);
    }

    // Stores a sample verdict of the reviewer on the proposal.
    private UUID insertSampleVerdict() {
        return DutyActionVerdictFixture.insertVerdict(jdbcTemplate,
                DutyActionVerdictFixture.sampleColumns(organizationId, proposalId, reviewerId));
    }

    // Stores a sample verdict, except for the named column, which gets the given value.
    private UUID insertVerdictWith(String column, Object value) {
        Map<String, Object> columns = DutyActionVerdictFixture.sampleColumns(organizationId, proposalId, reviewerId);
        columns.put(column, value);
        return DutyActionVerdictFixture.insertVerdict(jdbcTemplate, columns);
    }

    private long countVerdictsOfTheOrganization() {
        return count("SELECT count(*) FROM kaya.duty_action_verdicts WHERE organization_id = ?", organizationId);
    }

    private void assertRefused(ThrowingCallable write, String expectedMessagePart) {
        assertThatThrownBy(write)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(expectedMessagePart);
    }

    @Nested
    @DisplayName("Storing a verdict")
    class Storing {

        @ParameterizedTest
        @EnumSource(DutyActionDecision.class)
        @DisplayName("An approval and a refusal with the longest reason read back as they were stored, with their time")
        void verdictWithLongestReason_readsBackAsStoredWithItsTime(DutyActionDecision decision) {
            // Arrange: a verdict whose reason has the greatest length
            DutyActionVerdict verdict = DutyActionVerdict.builder()
                    .organizationId(organizationId)
                    .proposalId(proposalId)
                    .reviewerAgentUserId(reviewerId)
                    .reason("r".repeat(DutyJournalConstant.TEXT_MAX_LENGTH))
                    .decision(decision)
                    .build();

            // Act: the verdict is stored
            dutyActionVerdictRepository.saveAndFlush(verdict);

            // Assert: a later transaction reads the same verdict, and it has a time
            transaction.executeWithoutResult(status -> {
                DutyActionVerdict stored = entityManager.find(DutyActionVerdict.class, verdict.getId());
                assertThat(stored).isNotSameAs(verdict);
                assertThat(stored.getCreatedAt()).isNotNull();
                assertThat(stored.getUpdatedAt()).isNotNull();
                assertThat(stored).usingRecursiveComparison()
                        .ignoringFields("createdAt", "updatedAt")
                        .isEqualTo(verdict);
            });
        }

        @Test
        @DisplayName("The database knows the same decisions as the application, in the same order")
        void enumType_listsTheDecisionsOfTheJavaEnumInTheirOrder() {
            // Arrange: the Java names in their declared order
            List<String> decisions = new ArrayList<>();
            for (DutyActionDecision decision : DutyActionDecision.values()) {
                decisions.add(decision.name());
            }

            // Act: read the labels of the database type
            List<String> storedDecisions = jdbcTemplate.queryForList(
                    "SELECT unnest(enum_range(NULL::kaya_duty_action_decision_enum))::text", String.class);

            // Assert: both orders are equal
            assertThat(storedDecisions).containsExactlyElementsOf(decisions);
        }

        @Test
        @DisplayName("Another proposal takes a verdict of its own from the same reviewer")
        void otherProposal_takesItsOwnVerdict() {
            // Arrange: a judged proposal, and a second proposal
            insertSampleVerdict();
            UUID otherProposalId = insertOtherProposal();

            // Act: the second proposal is judged
            insertVerdictWith("proposal_id", otherProposalId);

            // Assert: both verdicts are on record
            assertThat(countVerdictsOfTheOrganization()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Changing a stored verdict")
    class Changing {

        @Test
        @DisplayName("A change to a loaded verdict never reaches the database")
        void changedDecisionAndReason_leaveTheRowAsItWas() {
            // Arrange: a stored refusal, and its row as it is now
            UUID verdictId = insertVerdictWith("decision", DutyActionDecision.REFUSED.name());
            Map<String, Object> rowBefore = jdbcTemplate.queryForMap(
                    "SELECT * FROM kaya.duty_action_verdicts WHERE id = ?", verdictId);

            // Act: the decision and the reason are changed past the missing setters, and the transaction commits
            transaction.executeWithoutResult(status -> {
                DutyActionVerdict loaded = entityManager.find(DutyActionVerdict.class, verdictId);
                ReflectionTestUtils.setField(loaded, "decision", DutyActionDecision.APPROVED);
                ReflectionTestUtils.setField(loaded, "reason", "Changed reason");
            });

            // Assert: every column still holds what it held, the time of the last change included
            Map<String, Object> rowAfter = jdbcTemplate.queryForMap(
                    "SELECT * FROM kaya.duty_action_verdicts WHERE id = ?", verdictId);
            assertThat(rowAfter).isEqualTo(rowBefore);
        }
    }

    @Nested
    @DisplayName("Refusing a verdict that breaks a rule")
    class Refusing {

        @ParameterizedTest
        @EnumSource(DutyActionDecision.class)
        @DisplayName("A proposal takes no second verdict, whether it decides the same or the opposite")
        void secondVerdictOnAProposal_isRefused(DutyActionDecision secondDecision) {
            // Arrange: the proposal is approved
            insertSampleVerdict();

            // Act and Assert: the second verdict is refused by the key over the proposal
            assertRefused(() -> insertVerdictWith("decision", secondDecision.name()),
                    "duty_action_verdicts_proposal_id_uk");

            // Assert: the first verdict is still the only one
            assertThat(countVerdictsOfTheOrganization()).isEqualTo(1);
        }

        @ParameterizedTest
        @ValueSource(strings = {"EXPIRED", "approved", ""})
        @DisplayName("Only a decision that is on the list, written exactly, can be given")
        void decisionThatIsNotOnTheList_isRefused(String decision) {
            // Act and Assert: the database type refuses the decision
            assertRefused(() -> insertVerdictWith("decision", decision),
                    "invalid input value for enum kaya_duty_action_decision_enum");

            // Assert: nothing is stored
            assertThat(countVerdictsOfTheOrganization()).isZero();
        }

        @Test
        @DisplayName("The reason of a verdict is not longer than 2000 characters")
        void reasonOf2001Characters_isRefused() {
            // Arrange: a reason that is one character too long
            String tooLongReason = "x".repeat(DutyJournalConstant.TEXT_MAX_LENGTH + 1);

            // Act and Assert: the verdict is refused by the length of its column
            assertRefused(() -> insertVerdictWith("reason", tooLongReason),
                    "value too long for type character varying(2000)");
        }

        @ParameterizedTest
        @ValueSource(strings = {"organization_id", "proposal_id", "reviewer_agent_user_id", "reason", "decision"})
        @DisplayName("A verdict cannot be stored with one of its parts missing")
        void missingColumn_isRefused(String column) {
            // Act and Assert: the verdict is refused because that part is missing
            assertRefused(() -> insertVerdictWith(column, null), "null value in column \"" + column + "\"");
        }

        @ParameterizedTest
        @CsvSource({
                "organization_id, duty_action_verdicts_organization_id_fk",
                "proposal_id, duty_action_verdicts_proposal_id_fk",
                "reviewer_agent_user_id, duty_action_verdicts_reviewer_agent_user_id_fk"
        })
        @DisplayName("A verdict cannot name an organization, proposal or reviewer that does not exist")
        void unknownReference_isRefused(String column, String foreignKey) {
            // Act and Assert: the verdict is refused by its key to what it names
            assertRefused(() -> insertVerdictWith(column, UUID.randomUUID()), foreignKey);
        }
    }

    @Nested
    @DisplayName("Deleting what a verdict belongs to")
    class Deleting {

        @Test
        @DisplayName("A proposal that has a verdict cannot be deleted")
        void proposalWithAVerdict_isNotDeleted() {
            // Arrange: the proposal is judged
            insertSampleVerdict();

            // Act and Assert: the delete is refused by the key from the verdict to the proposal
            assertRefused(() -> jdbcTemplate.update("DELETE FROM kaya.duty_action_proposals WHERE id = ?", proposalId),
                    "duty_action_verdicts_proposal_id_fk");
        }

        @Test
        @DisplayName("A reviewer that has given a verdict cannot be deleted")
        void reviewerWithAVerdict_isNotDeleted() {
            // Arrange: the reviewer judged the proposal
            insertSampleVerdict();

            // Act and Assert: the delete is refused by the key from the verdict to the reviewer
            assertRefused(() -> jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", reviewerId),
                    "duty_action_verdicts_reviewer_agent_user_id_fk");
        }

        @Test
        @DisplayName("Deleting the organization deletes its verdicts with its proposals")
        void deletedOrganization_takesItsVerdictAlong() {
            // Arrange: the proposal is judged
            UUID verdictId = insertSampleVerdict();

            // Act: the row of the organization is deleted
            jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);

            // Assert: the verdict is gone
            assertThat(count("SELECT count(*) FROM kaya.duty_action_verdicts WHERE id = ?", verdictId)).isZero();
        }
    }

    @Nested
    @DisplayName("Looking up whether a proposal is judged")
    class LookingUp {

        @Test
        @DisplayName("The verdict of a proposal is found by the proposal")
        void judgedProposal_isFound() {
            // Arrange: the proposal is judged
            insertSampleVerdict();

            // Act: the verdict is looked up
            boolean found = dutyActionVerdictRepository.existsByProposalId(proposalId);

            // Assert: it is found
            assertThat(found).isTrue();
        }

        @Test
        @DisplayName("The verdict of one proposal does not count for another")
        void proposalWithoutAVerdict_isNotFound() {
            // Arrange: one proposal is judged, a second one is not
            insertSampleVerdict();
            UUID otherProposalId = insertOtherProposal();

            // Act: the verdict of the second proposal is looked up
            boolean found = dutyActionVerdictRepository.existsByProposalId(otherProposalId);

            // Assert: none is found
            assertThat(found).isFalse();
        }
    }

    @Nested
    @DisplayName("Finding the verdict on a proposal of an organization")
    class Finding {

        @Test
        @DisplayName("The organization of a judged proposal finds its verdict")
        void judgedProposalOfTheOrganization_givesItsVerdict() {
            // Arrange: the proposal is judged
            UUID verdictId = insertSampleVerdict();

            // Act: the organization looks for the verdict
            Optional<DutyActionVerdict> foundVerdict = dutyActionVerdictRepository
                    .findByProposalIdAndOrganizationId(proposalId, organizationId);

            // Assert: it finds that verdict, with its decision and reason
            assertThat(foundVerdict).isPresent();
            assertThat(foundVerdict.get().getId()).isEqualTo(verdictId);
            assertThat(foundVerdict.get().getDecision()).isEqualTo(DutyActionDecision.APPROVED);
            assertThat(foundVerdict.get().getReason()).isEqualTo(DutyActionVerdictFixture.REASON);
        }

        @Test
        @DisplayName("Another organization does not find the verdict")
        void otherOrganization_findsNothing() {
            // Arrange: the proposal is judged, and there is a second organization
            insertSampleVerdict();
            UUID otherOrganizationId = createOrganization().getId();

            // Act: the second organization looks for the verdict
            Optional<DutyActionVerdict> foundVerdict = dutyActionVerdictRepository
                    .findByProposalIdAndOrganizationId(proposalId, otherOrganizationId);

            // Assert: it finds nothing
            assertThat(foundVerdict).isEmpty();
        }

        @Test
        @DisplayName("The verdict on one proposal is not found for another proposal of the organization")
        void otherProposal_findsNothing() {
            // Arrange: one proposal is judged, a second one is not
            insertSampleVerdict();
            UUID otherProposalId = insertOtherProposal();

            // Act: the organization looks for a verdict on the second proposal
            Optional<DutyActionVerdict> foundVerdict = dutyActionVerdictRepository
                    .findByProposalIdAndOrganizationId(otherProposalId, organizationId);

            // Assert: it finds nothing
            assertThat(foundVerdict).isEmpty();
        }
    }
}
