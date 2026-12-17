package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves V1_2_212 on a scratch database: every typed approval is kept as a NO_CHANGE review carrying the old text,
 * written by the risk's last editor or else the earliest joined active, live OWNER; every APPROVED risk moves to
 * IN_REVIEW with its approval day and no approver; approved_by_id replaces approved_by; the approval check requires an
 * approver for an APPROVED risk; and an organization with nobody to author the history stops the migration, naming it.
 *
 * Bigger picture:
 * ISO/IEC 27001 6.1.3 f) asks for the risk owners' own approval, so an approval typed by an administrator is no
 * longer shown as one but stays in the review history. The schema at 1.2.209 is built once for the class and every
 * test seeds and migrates its own copy on the server of the application's database (see ScratchDatabases), so the
 * database the application runs on is never touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@DisplayName("V1_2_212 risk approval from typed text to the owner")
class ComplianceRiskOwnerApprovalMigrationIT extends ObaIntegrationTest {

    // The schema before the owner approves risks.
    private static final String BEFORE = "1.2.209";

    // The migration under test.
    private static final String AFTER = "1.2.212";

    // The prefix of the note that keeps a typed approval in the review history.
    private static final String LEGACY_NOTE_PREFIX = "Approved before owner approval: ";

    // The template database at BEFORE, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

    // Spaces the membership join times, so the earliest member is the one created first.
    private int joinDay;

    /**
     * Purpose:
     * Builds the template database at the schema before the migration.
     *
     * Bigger picture:
     * Migrating once per class keeps the tests fast; each test works on its own copy.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param dataSource the connection settings of the application's database server
     * @throws SQLException if the template cannot be created
     */
    @BeforeAll
    static void createTemplate(@Autowired DataSourceProperties dataSource) throws SQLException {
        databases = ScratchDatabases.migratedTo(dataSource, BEFORE);
    }

    /**
     * Purpose:
     * Drops the template database.
     *
     * Bigger picture:
     * Leaves the database server as the class found it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws SQLException if the template cannot be dropped
     */
    @AfterAll
    static void dropTemplate() throws SQLException {
        // The template exists only when the class set-up got that far.
        if (databases != null) {
            databases.close();
        }
    }

    /**
     * Purpose:
     * Copies the template for one test and connects to the copy.
     *
     * Bigger picture:
     * Each test seeds its own rows, so no test sees another's data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws SQLException if the copy cannot be created
     */
    @BeforeEach
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
        joinDay = 0;
    }

    /**
     * Purpose:
     * Drops the copy of the test.
     *
     * Bigger picture:
     * Leaves only the template for the next test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws SQLException if the copy cannot be dropped
     */
    @AfterEach
    void dropScratchDatabase() throws SQLException {
        // The copy exists only when the test set-up got that far.
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    /**
     * Purpose:
     * Stores an active organization.
     *
     * Bigger picture:
     * Every risk and membership belongs to an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @return the ID of the organization
     */
    private UUID anOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id, "org " + id);
        return id;
    }

    /**
     * Purpose:
     * Stores a user and its membership of the organization, joined one day after the membership stored before it.
     *
     * Bigger picture:
     * The backfill picks the author of a review by membership role, status, deletion and join time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId the organization
     * @param role the membership role, such as OWNER or ADMIN
     * @param status ACTIVE or DISABLED
     * @param deleted whether the membership is soft deleted
     * @return the ID of the user
     */
    private UUID aMember(UUID organizationId, String role, String status, boolean deleted) {
        UUID userId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", userId, userId + "@example.test");
        joinDay = joinDay + 1;
        jdbc.update("INSERT INTO shrine.organization_members (id, organization_id, user_id, role, status, deleted, "
                + "created_at) VALUES (?, ?, ?, ?::shrine_organization_member_role_enum, "
                + "?::shrine_organization_member_status_enum, ?, "
                + "TIMESTAMPTZ '2025-01-01 00:00:00+00' + (? * INTERVAL '1 day'))",
                UUID.randomUUID(), organizationId, userId, role, status, deleted, joinDay);
        return userId;
    }

    /**
     * Purpose:
     * Stores a risk owned by the given member, with the given approval, approval day, typed approvers, last editor
     * and next review.
     *
     * Bigger picture:
     * The tests seed the approval states the old schema allowed: APPROVED, IN_REVIEW with or without its last
     * approval, and DRAFT.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId the organization
     * @param number the risk number
     * @param ownerId the user who owns the risk
     * @param approval DRAFT, IN_REVIEW or APPROVED
     * @param approvedOn the approval day, or null
     * @param approvedBy the typed approvers, or null
     * @param updatedById the last editor, or null
     * @param nextReviewOn the planned next review, or null
     * @return the ID of the risk
     */
    private UUID aRisk(UUID organizationId, int number, UUID ownerId, String approval, LocalDate approvedOn,
                       String approvedBy, UUID updatedById, LocalDate nextReviewOn) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.compliance_risks (id, organization_id, number, key, title, owner_id, "
                + "likelihood, impact, treatment, status, approval, approved_on, approved_by, updated_by_id, "
                + "next_review_on) VALUES (?, ?, ?, ?, 'Data leak', ?, 4, 4, "
                + "'REDUCTION'::kazan_compliance_risk_treatment_enum, 'OPEN'::kazan_compliance_risk_status_enum, "
                + "?::kazan_compliance_risk_approval_enum, ?, ?, ?, ?)",
                id, organizationId, number, "KRSK-" + number, ownerId, approval, approvedOn, approvedBy, updatedById,
                nextReviewOn);
        return id;
    }

    /**
     * Purpose:
     * Reads the approval columns of a risk after the migration.
     *
     * Bigger picture:
     * The tests check the approval state, its day and its approver together.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param riskId the risk
     * @return approval, approved_on and approved_by_id by column name
     */
    private Map<String, Object> theApprovalOf(UUID riskId) {
        return jdbc.queryForMap("SELECT approval::text AS approval, approved_on, approved_by_id "
                + "FROM kazan.compliance_risks WHERE id = ?", riskId);
    }

    /**
     * Purpose:
     * Reads the reviews of a risk with their reviewer count.
     *
     * Bigger picture:
     * The backfill writes at most one review per risk, without reviewers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param riskId the risk
     * @return one map per review, by column name
     */
    private List<Map<String, Object>> theReviewsOf(UUID riskId) {
        return jdbc.queryForList("SELECT review.organization_id, review.reviewed_on, review.outcome::text AS outcome, "
                + "review.note, review.next_review_on, review.created_by_id, "
                + "(SELECT count(*) FROM kazan.compliance_risk_review_reviewers reviewer "
                + "WHERE reviewer.review_id = review.id) AS reviewers "
                + "FROM kazan.compliance_risk_reviews review WHERE review.risk_id = ?", riskId);
    }

    /**
     * Purpose:
     * Lists the columns of the risk table.
     *
     * Bigger picture:
     * Shows whether approved_by is gone or, after a failed migration, still there.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @return the column names
     */
    private List<String> theRiskColumns() {
        return jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_schema = 'kazan' "
                + "AND table_name = 'compliance_risks'", String.class);
    }

    /**
     * Purpose:
     * Checks that a typed approval becomes a NO_CHANGE review dated on the approval day, carrying the old text,
     * written by the risk's last editor, keeping a next review after it, and that the risk moves to IN_REVIEW with
     * its approval day and no approver.
     *
     * Bigger picture:
     * The typed text was no approval by the risk owner, so it leaves the risk and stays readable in its history.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A typed approval becomes a NO_CHANGE review by the last editor, and the risk is IN_REVIEW keeping its day")
    void typedApproval_becomesAReviewAndTheRiskGoesInReview() {
        // Arrange: an APPROVED risk edited by the admin, with a next review after the approval.
        UUID organizationId = anOrganization();
        UUID owner = aMember(organizationId, "OWNER", "ACTIVE", false);
        UUID admin = aMember(organizationId, "ADMIN", "ACTIVE", false);
        LocalDate approvedOn = LocalDate.of(2026, 11, 18);
        LocalDate nextReviewOn = LocalDate.of(2027, 11, 18);
        UUID risk = aRisk(organizationId, 1, owner, "APPROVED", approvedOn, "CISO and CEO", admin, nextReviewOn);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        // The risk is IN_REVIEW, keeps the day of the old approval and has no approver.
        Map<String, Object> approval = theApprovalOf(risk);
        assertThat(approval.get("approval")).isEqualTo("IN_REVIEW");
        assertThat(approval.get("approved_on").toString()).isEqualTo(approvedOn.toString());
        assertThat(approval.get("approved_by_id")).isNull();
        // One NO_CHANGE review keeps the text, dated on the approval day by the last editor, without reviewers.
        List<Map<String, Object>> reviews = theReviewsOf(risk);
        assertThat(reviews).hasSize(1);
        Map<String, Object> review = reviews.get(0);
        assertThat(review.get("organization_id")).isEqualTo(organizationId);
        assertThat(review.get("outcome")).isEqualTo("NO_CHANGE");
        assertThat(review.get("note")).isEqualTo(LEGACY_NOTE_PREFIX + "CISO and CEO");
        assertThat(review.get("reviewed_on").toString()).isEqualTo(approvedOn.toString());
        assertThat(review.get("next_review_on").toString()).isEqualTo(nextReviewOn.toString());
        assertThat(review.get("created_by_id")).isEqualTo(admin);
        assertThat(((Number) review.get("reviewers")).longValue()).isZero();
    }

    /**
     * Purpose:
     * Checks that a risk without a last editor gets its review written by the earliest joined active, live OWNER,
     * and that a next review not after the approval day becomes the approval day plus one year.
     *
     * Bigger picture:
     * A review needs an author and a next review after it; the migration takes the member who certainly may act for
     * the organization and plans the reassessment a year on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("Without a last editor the earliest active, live OWNER writes the review, planned a year on when needed")
    void noLastEditor_theEarliestActiveOwnerWritesTheReview() {
        // Arrange
        // Earlier members that may not be picked: a disabled OWNER, a removed OWNER and an ADMIN.
        UUID organizationId = anOrganization();
        aMember(organizationId, "OWNER", "DISABLED", false);
        aMember(organizationId, "OWNER", "ACTIVE", true);
        aMember(organizationId, "ADMIN", "ACTIVE", false);
        UUID firstOwner = aMember(organizationId, "OWNER", "ACTIVE", false);
        UUID laterOwner = aMember(organizationId, "OWNER", "ACTIVE", false);
        // A risk IN_REVIEW keeping its last approval, never edited, with a next review before the approval day.
        LocalDate approvedOn = LocalDate.of(2026, 6, 1);
        UUID risk = aRisk(organizationId, 1, laterOwner, "IN_REVIEW", approvedOn, "Board", null,
                LocalDate.of(2026, 5, 1));

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: the first active, live OWNER wrote the review, and the next review is a year after the approval.
        List<Map<String, Object>> reviews = theReviewsOf(risk);
        assertThat(reviews).hasSize(1);
        assertThat(reviews.get(0).get("created_by_id")).isEqualTo(firstOwner);
        assertThat(reviews.get(0).get("next_review_on").toString()).isEqualTo(approvedOn.plusYears(1).toString());
        assertThat(reviews.get(0).get("note")).isEqualTo(LEGACY_NOTE_PREFIX + "Board");
        // Assert: the risk stays IN_REVIEW with its approval day and no approver.
        assertThat(theApprovalOf(risk).get("approval")).isEqualTo("IN_REVIEW");
        assertThat(theApprovalOf(risk).get("approved_by_id")).isNull();
    }

    /**
     * Purpose:
     * Checks that a draft and a risk in review without an approval get no review and keep their approval state.
     *
     * Bigger picture:
     * Only a typed approval is moved to the history; a risk nobody approved gets no invented record.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A draft and a risk in review without an approval get no review and keep their state")
    void unapprovedRisks_getNoReview() {
        // Arrange: a draft and a risk in review without approval data, in an organization with an OWNER.
        UUID organizationId = anOrganization();
        UUID owner = aMember(organizationId, "OWNER", "ACTIVE", false);
        UUID draft = aRisk(organizationId, 1, owner, "DRAFT", null, null, null, null);
        UUID inReview = aRisk(organizationId, 2, owner, "IN_REVIEW", null, null, null, null);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: neither risk has a review, and each keeps its state.
        assertThat(theReviewsOf(draft)).isEmpty();
        assertThat(theReviewsOf(inReview)).isEmpty();
        assertThat(theApprovalOf(draft).get("approval")).isEqualTo("DRAFT");
        assertThat(theApprovalOf(inReview).get("approval")).isEqualTo("IN_REVIEW");
    }

    /**
     * Purpose:
     * Checks that typed approvals with neither a last editor nor an active, live OWNER stop the migration, naming
     * the organization, and that the migration rolls back.
     *
     * Bigger picture:
     * The migration refuses to invent the author of a review, and the message tells the operator which organization
     * to fix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A typed approval with no last editor and no active, live OWNER stops the migration, naming the organization")
    void noAuthor_failsNamingTheOrganization() {
        // Arrange: an organization whose only OWNER is disabled, with an approved risk never edited.
        UUID organizationId = anOrganization();
        UUID disabledOwner = aMember(organizationId, "OWNER", "DISABLED", false);
        aMember(organizationId, "ADMIN", "ACTIVE", false);
        aRisk(organizationId, 1, disabledOwner, "APPROVED", LocalDate.of(2026, 11, 18), "CISO", null, null);

        // Act and Assert: the migration fails with a message that names the organization.
        assertThatThrownBy(() -> databases.migrate(scratchName, AFTER))
                .isInstanceOf(FlywayException.class)
                .hasMessageContaining(organizationId.toString());
        // Assert: the migration rolled back, so the typed approvers are still there.
        assertThat(theRiskColumns()).contains("approved_by").doesNotContain("approved_by_id");
    }

    /**
     * Purpose:
     * Checks that approved_by_id replaced approved_by and that the approval check refuses an APPROVED risk without
     * an approver and a draft with one, and keeps an approved risk with both.
     *
     * Bigger picture:
     * The register never shows an approval nobody gave, which the database keeps enforcing on the new column.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("approved_by is gone and the approval check requires the approver of an approved risk")
    void migration_replacesTheColumnAndTheApprovalCheck() {
        // Arrange: an organization with an active OWNER and a draft risk.
        UUID organizationId = anOrganization();
        UUID owner = aMember(organizationId, "OWNER", "ACTIVE", false);
        UUID risk = aRisk(organizationId, 1, owner, "DRAFT", null, null, null, null);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: approved_by_id replaced approved_by.
        assertThat(theRiskColumns()).contains("approved_by_id").doesNotContain("approved_by");
        // Assert: an APPROVED risk without an approver is refused, and a draft with one too.
        assertThatThrownBy(() -> jdbc.update("UPDATE kazan.compliance_risks SET approval = 'APPROVED', "
                + "approved_on = DATE '2026-12-17' WHERE id = ?", risk))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_risks_approval_ck");
        assertThatThrownBy(() -> jdbc.update("UPDATE kazan.compliance_risks SET approved_by_id = ? WHERE id = ?",
                owner, risk))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_risks_approval_ck");
        // Assert: the owner's approval with day and approver is stored.
        jdbc.update("UPDATE kazan.compliance_risks SET approval = 'APPROVED', approved_on = DATE '2026-12-17', "
                + "approved_by_id = ? WHERE id = ?", owner, risk);
        assertThat(theApprovalOf(risk).get("approved_by_id")).isEqualTo(owner);
    }

    /**
     * Purpose:
     * Checks that a soft deleted APPROVED risk without a next review still gets exactly one NO_CHANGE review, planned
     * a year after its approval, and moves to IN_REVIEW keeping its approval day without an approver.
     *
     * Bigger picture:
     * A deleted risk stays in the audit history, so its typed approval is kept like any other, and a missing next
     * review must not stop the backfill.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A deleted APPROVED risk without a next review gets one NO_CHANGE review and goes IN_REVIEW")
    void deletedRiskWithoutNextReview_getsOneReviewAndGoesInReview() {
        // Arrange: a soft deleted APPROVED risk, edited by the owner, with no next review planned.
        UUID organizationId = anOrganization();
        UUID owner = aMember(organizationId, "OWNER", "ACTIVE", false);
        LocalDate approvedOn = LocalDate.of(2026, 3, 2);
        UUID risk = aRisk(organizationId, 1, owner, "APPROVED", approvedOn, "CISO", owner, null);
        jdbc.update("UPDATE kazan.compliance_risks SET deleted = TRUE WHERE id = ?", risk);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert
        // Exactly one NO_CHANGE review keeps the text, planned a year after the approval.
        List<Map<String, Object>> reviews = theReviewsOf(risk);
        assertThat(reviews).hasSize(1);
        assertThat(reviews.get(0).get("outcome")).isEqualTo("NO_CHANGE");
        assertThat(reviews.get(0).get("note")).isEqualTo(LEGACY_NOTE_PREFIX + "CISO");
        assertThat(reviews.get(0).get("next_review_on").toString()).isEqualTo(approvedOn.plusYears(1).toString());
        // The risk is IN_REVIEW, keeps its approval day and has no approver.
        Map<String, Object> approval = theApprovalOf(risk);
        assertThat(approval.get("approval")).isEqualTo("IN_REVIEW");
        assertThat(approval.get("approved_on").toString()).isEqualTo(approvedOn.toString());
        assertThat(approval.get("approved_by_id")).isNull();
    }

    /**
     * Purpose:
     * Checks that an organization whose only OWNER is disabled migrates when the risk's last editor is an ADMIN, and
     * that the ADMIN writes the review.
     *
     * Bigger picture:
     * The fallback to an active OWNER is needed only for a risk without a last editor, so a disabled OWNER must not
     * stop the migration of an organization whose risks all name their editor.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("With only a disabled OWNER, the ADMIN who last edited the risk writes the review")
    void disabledOnlyOwner_theLastEditingAdminWritesTheReview() {
        // Arrange: the only OWNER is disabled, and an ADMIN last edited the APPROVED risk.
        UUID organizationId = anOrganization();
        UUID owner = aMember(organizationId, "OWNER", "DISABLED", false);
        UUID admin = aMember(organizationId, "ADMIN", "ACTIVE", false);
        UUID risk = aRisk(organizationId, 1, owner, "APPROVED", LocalDate.of(2026, 11, 18), "CISO", admin,
                LocalDate.of(2027, 11, 18));

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: the migration ran, and the ADMIN wrote the single review.
        assertThat(theRiskColumns()).contains("approved_by_id").doesNotContain("approved_by");
        List<Map<String, Object>> reviews = theReviewsOf(risk);
        assertThat(reviews).hasSize(1);
        assertThat(reviews.get(0).get("created_by_id")).isEqualTo(admin);
    }
}
