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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.duty.support.DutyFixture;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal;
import com.korur.oba.apps.kaya.dutyaction.entity.DutyActionVerdict;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionProposalRepository;
import com.korur.oba.apps.kaya.dutyaction.repository.DutyActionVerdictRepository;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;
import com.korur.oba.apps.kaya.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves that the proposal entity maps onto the migrated PostgreSQL schema, that a stored proposal is never changed,
 * and that the database refuses a proposal that breaks its rules, a second proposal with the same attempt at an
 * action and a delete that would erase a proposal.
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
class DutyActionProposalTablesIT extends ObaIntegrationTest {

    private static final int FINGERPRINT_MAX_LENGTH = 64;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private DutyActionProposalRepository dutyActionProposalRepository;

    @Autowired
    private DutyActionVerdictRepository dutyActionVerdictRepository;

    private TransactionTemplate transaction;
    private UUID organizationId;
    private UUID agentUserId;
    private UUID personId;
    private UUID dutyId;
    private UUID runId;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        organizationId = createOrganization().getId();
        agentUserId = createUser().getId();
        personId = createUser().getId();
        dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
        runId = DutyFixture.insertRun(jdbcTemplate, organizationId, dutyId, agentUserId, personId,
                AgentRunState.QUEUED);
    }

    // Stores a sample proposal of the run for the duty.
    private UUID insertSampleProposal() {
        return DutyActionProposalFixture.insertProposal(jdbcTemplate,
                DutyActionProposalFixture.sampleColumns(organizationId, dutyId, runId));
    }

    // Stores a sample proposal, except for the named column, which gets the given value.
    private UUID insertProposalWith(String column, Object value) {
        Map<String, Object> columns = DutyActionProposalFixture.sampleColumns(organizationId, dutyId, runId);
        columns.put(column, value);
        return DutyActionProposalFixture.insertProposal(jdbcTemplate, columns);
    }

    // Stores the given attempt of the sample action.
    private UUID insertSampleAttempt(Integer attempt) {
        return DutyActionProposalFixture.insertAttempt(jdbcTemplate,
                DutyActionProposalFixture.sampleColumns(organizationId, dutyId, runId), attempt);
    }

    private long countProposalsOfTheOrganization() {
        return count("SELECT count(*) FROM kaya.duty_action_proposals WHERE organization_id = ?", organizationId);
    }

    private void assertRefused(ThrowingCallable write, String expectedMessagePart) {
        assertThatThrownBy(write)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(expectedMessagePart);
    }

    @Nested
    @DisplayName("Storing a proposal")
    class Storing {

        @ParameterizedTest
        @EnumSource(DutyActionKind.class)
        @DisplayName("A proposal of every kind with the longest texts reads back as it was stored, with its time")
        void proposalWithLongestTexts_readsBackAsStoredWithItsTime(DutyActionKind kind) {
            // Arrange: a proposal whose two texts differ and have the greatest length
            DutyActionProposal proposal = DutyActionProposal.builder()
                    .organizationId(organizationId)
                    .dutyId(dutyId)
                    .runId(runId)
                    .actionValues(Map.of("campaign", "sample-campaign", "note", "sample-note"))
                    .reason("r".repeat(DutyJournalConstant.TEXT_MAX_LENGTH))
                    .expectation("e".repeat(DutyJournalConstant.TEXT_MAX_LENGTH))
                    .fingerprint("f".repeat(FINGERPRINT_MAX_LENGTH))
                    .kind(kind)
                    .attempt(3)
                    .build();

            // Act: the proposal is stored
            dutyActionProposalRepository.saveAndFlush(proposal);

            // Assert: a later transaction reads the same proposal, and it has a time
            transaction.executeWithoutResult(status -> {
                DutyActionProposal stored = entityManager.find(DutyActionProposal.class, proposal.getId());
                assertThat(stored).isNotSameAs(proposal);
                assertThat(stored.getCreatedAt()).isNotNull();
                assertThat(stored.getUpdatedAt()).isNotNull();
                assertThat(stored).usingRecursiveComparison()
                        .ignoringFields("createdAt", "updatedAt")
                        .isEqualTo(proposal);
            });
        }

        @Test
        @DisplayName("An insert that does not name the attempt, as the previous release does, stores attempt 1")
        void insertWithoutAttempt_isStoredAsTheFirstAttempt() {
            // Act: a proposal is stored without naming the attempt
            UUID proposalId = insertSampleProposal();

            // Assert: it is the first attempt
            assertThat(jdbcTemplate.queryForObject("SELECT attempt FROM kaya.duty_action_proposals WHERE id = ?",
                    Integer.class, proposalId)).isEqualTo(1);
        }

        @Test
        @DisplayName("The database knows the same kinds of action as the application, in the same order")
        void enumType_listsTheKindsOfTheJavaEnumInTheirOrder() {
            // Arrange: the Java names in their declared order
            List<String> kinds = new ArrayList<>();
            for (DutyActionKind kind : DutyActionKind.values()) {
                kinds.add(kind.name());
            }

            // Act: read the labels of the database type
            List<String> storedKinds = jdbcTemplate.queryForList(
                    "SELECT unnest(enum_range(NULL::kaya_duty_action_kind_enum))::text", String.class);

            // Assert: both orders are equal
            assertThat(storedKinds).containsExactlyElementsOf(kinds);
        }

        @Test
        @DisplayName("A duty may have different actions, and another duty may have the same action")
        void otherFingerprintOrOtherDuty_isStored() {
            // Arrange: a stored proposal, and a second duty of the organization
            insertSampleProposal();
            UUID otherDutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);

            // Act: another action for the same duty, and the same action for the other duty
            insertProposalWith("fingerprint", "other-fingerprint");
            insertProposalWith("duty_id", otherDutyId);

            // Assert: all three proposals are on record
            assertThat(countProposalsOfTheOrganization()).isEqualTo(3);
        }
    }

    @Nested
    @DisplayName("Changing a stored proposal")
    class Changing {

        @Test
        @DisplayName("A change to a loaded proposal never reaches the database")
        void changedReasonAndValues_leaveTheRowAsItWas() {
            // Arrange: a stored proposal, and its row as it is now
            UUID proposalId = insertSampleProposal();
            Map<String, Object> rowBefore = jdbcTemplate.queryForMap(
                    "SELECT * FROM kaya.duty_action_proposals WHERE id = ?", proposalId);

            // Act: the reason and the values are changed past the missing setters, and the transaction commits
            transaction.executeWithoutResult(status -> {
                DutyActionProposal loaded = entityManager.find(DutyActionProposal.class, proposalId);
                ReflectionTestUtils.setField(loaded, "reason", "Changed reason");
                Map<String, String> changedValues = new LinkedHashMap<>(loaded.getActionValues());
                changedValues.put("budget", "sample-budget");
                ReflectionTestUtils.setField(loaded, "actionValues", changedValues);
            });

            // Assert: every column still holds what it held, the time of the last change included
            Map<String, Object> rowAfter = jdbcTemplate.queryForMap(
                    "SELECT * FROM kaya.duty_action_proposals WHERE id = ?", proposalId);
            assertThat(rowAfter).isEqualTo(rowBefore);
        }
    }

    @Nested
    @DisplayName("Refusing a proposal that breaks a rule")
    class Refusing {

        @ParameterizedTest
        @ValueSource(strings = {"ADS_CAMPAIGN_DELETE", "ads_campaign_pause", ""})
        @DisplayName("Only a kind that is on the list, written exactly, can be proposed")
        void kindThatIsNotOnTheList_isRefused(String kind) {
            // Act and Assert: the database type refuses the kind
            assertRefused(() -> insertProposalWith("kind", kind),
                    "invalid input value for enum kaya_duty_action_kind_enum");

            // Assert: nothing is stored
            assertThat(countProposalsOfTheOrganization()).isZero();
        }

        @Test
        @DisplayName("A duty has each attempt at an action only once, and takes the next attempt")
        void sameAttemptAgain_isRefusedAndTheNextIsStored() {
            // Arrange: the duty has the first attempt at the action
            insertSampleProposal();

            // Act and Assert: a second first attempt is refused by the key over duty, fingerprint and attempt
            assertRefused(() -> insertSampleAttempt(1), "duty_action_proposals_duty_id_fingerprint_attempt_uk");

            // Act: the second attempt is stored
            insertSampleAttempt(2);

            // Assert: both attempts are on record
            assertThat(countProposalsOfTheOrganization()).isEqualTo(2);
        }

        @Test
        @DisplayName("A proposal cannot be stored with an empty attempt")
        void missingAttempt_isRefused() {
            // Act and Assert: naming the attempt without a value does not fall back to the default
            assertRefused(() -> insertSampleAttempt(null), "null value in column \"attempt\"");
        }

        @ParameterizedTest
        @ValueSource(strings = {"reason", "expectation"})
        @DisplayName("No text of a proposal is longer than 2000 characters")
        void textOf2001Characters_isRefused(String textColumn) {
            // Arrange: a text that is one character too long
            String tooLongText = "x".repeat(DutyJournalConstant.TEXT_MAX_LENGTH + 1);

            // Act and Assert: the proposal is refused by the length of its column
            assertRefused(() -> insertProposalWith(textColumn, tooLongText),
                    "value too long for type character varying(2000)");
        }

        @Test
        @DisplayName("A fingerprint is not longer than 64 characters")
        void fingerprintOf65Characters_isRefused() {
            // Arrange: a fingerprint that is one character too long
            String tooLongFingerprint = "f".repeat(FINGERPRINT_MAX_LENGTH + 1);

            // Act and Assert: the proposal is refused by the length of its column
            assertRefused(() -> insertProposalWith("fingerprint", tooLongFingerprint),
                    "value too long for type character varying(64)");
        }

        @ParameterizedTest
        @ValueSource(strings = {"organization_id", "duty_id", "run_id", "action_values", "reason", "expectation",
                "fingerprint", "kind"})
        @DisplayName("A proposal cannot be stored with one of its parts missing")
        void missingColumn_isRefused(String column) {
            // Act and Assert: the proposal is refused because that part is missing
            assertRefused(() -> insertProposalWith(column, null), "null value in column \"" + column + "\"");
        }

        @ParameterizedTest
        @CsvSource({
                "organization_id, duty_action_proposals_organization_id_fk",
                "duty_id, duty_action_proposals_duty_id_fk",
                "run_id, duty_action_proposals_run_id_fk"
        })
        @DisplayName("A proposal cannot name an organization, duty or run that does not exist")
        void unknownReference_isRefused(String column, String foreignKey) {
            // Act and Assert: the proposal is refused by its key to what it names
            assertRefused(() -> insertProposalWith(column, UUID.randomUUID()), foreignKey);
        }
    }

    @Nested
    @DisplayName("Deleting what a proposal belongs to")
    class Deleting {

        @Test
        @DisplayName("A run that has a proposal cannot be deleted")
        void runWithAProposal_isNotDeleted() {
            // Arrange: the run made a proposal
            insertSampleProposal();

            // Act and Assert: the delete is refused by the key from the proposal to the run
            assertRefused(() -> jdbcTemplate.update("DELETE FROM kaya.agent_runs WHERE id = ?", runId),
                    "duty_action_proposals_run_id_fk");
        }

        @Test
        @DisplayName("A duty that has a proposal cannot be deleted")
        void dutyWithAProposal_isNotDeleted() {
            // Arrange: a duty without a run of its own, because a run would already refuse the delete of its duty
            UUID dutyWithoutRun = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);
            // The duty has a proposal that names the run of the other duty.
            insertProposalWith("duty_id", dutyWithoutRun);

            // Act and Assert: the delete is refused by the key from the proposal to the duty
            assertRefused(() -> jdbcTemplate.update("DELETE FROM kaya.duties WHERE id = ?", dutyWithoutRun),
                    "duty_action_proposals_duty_id_fk");
        }

        @Test
        @DisplayName("Deleting the organization deletes its proposals with its duties and runs")
        void deletedOrganization_takesItsProposalAlong() {
            // Arrange: the run made a proposal
            UUID proposalId = insertSampleProposal();

            // Act: the row of the organization is deleted
            jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);

            // Assert: the proposal is gone
            assertThat(count("SELECT count(*) FROM kaya.duty_action_proposals WHERE id = ?", proposalId)).isZero();
        }
    }

    @Nested
    @DisplayName("Looking up the latest attempt at an action and its verdict")
    class LookingUp {

        @Test
        @DisplayName("The highest attempt is the latest one, whatever the order in which the attempts were stored")
        void severalAttempts_findsTheHighest() {
            // Arrange: the third attempt is stored before the others
            UUID thirdId = insertSampleAttempt(3);
            insertSampleAttempt(1);
            insertSampleAttempt(2);

            // Act: the latest attempt is looked up
            Optional<DutyActionProposal> latest = dutyActionProposalRepository
                    .findFirstByDutyIdAndFingerprintOrderByAttemptDesc(dutyId, DutyActionProposalFixture.FINGERPRINT);

            // Assert: it is the third one
            assertThat(latest).map(DutyActionProposal::getId).contains(thirdId);
        }

        @Test
        @DisplayName("Neither another action of the duty nor the same action of another duty counts")
        void otherFingerprintOrOtherDuty_isNotFound() {
            // Arrange: the duty has a proposal, and a second duty has none
            insertSampleProposal();
            UUID otherDutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, personId);

            // Act: another action of the duty, and the same action of the other duty, are looked up
            Optional<DutyActionProposal> otherAction = dutyActionProposalRepository
                    .findFirstByDutyIdAndFingerprintOrderByAttemptDesc(dutyId, "other-fingerprint");
            Optional<DutyActionProposal> otherDuty = dutyActionProposalRepository
                    .findFirstByDutyIdAndFingerprintOrderByAttemptDesc(otherDutyId,
                            DutyActionProposalFixture.FINGERPRINT);

            // Assert: neither is found
            assertThat(otherAction).isEmpty();
            assertThat(otherDuty).isEmpty();
        }

        @Test
        @DisplayName("A verdict that names another organization is still found, so it never reads as no verdict")
        void verdictOfAnotherOrganization_isFoundByItsProposal() {
            // Arrange: the verdict on the proposal names a second organization
            UUID proposalId = insertSampleProposal();
            UUID verdictId = DutyActionVerdictFixture.insertVerdict(jdbcTemplate,
                    DutyActionVerdictFixture.sampleColumns(createOrganization().getId(), proposalId, personId));

            // Act: the verdict is looked up by the proposal
            Optional<DutyActionVerdict> verdict = dutyActionVerdictRepository.findByProposalId(proposalId);

            // Assert: it is found
            assertThat(verdict).map(DutyActionVerdict::getId).contains(verdictId);
        }
    }
}
