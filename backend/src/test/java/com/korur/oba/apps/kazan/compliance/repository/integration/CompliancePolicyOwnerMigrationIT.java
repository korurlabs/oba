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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves V1_2_217 on a scratch database: every policy, soft deleted ones included, gets the earliest joined active,
 * live OWNER of its organization as owner, the old owner role is kept in the text where the text lacks it, an
 * organization with policies but no such OWNER stops the migration naming it, and owner_id is required.
 *
 * Bigger picture:
 * ISO/IEC 27001 5.2 and A.5.1 expect policies owned by someone accountable, so the free text owner role becomes a
 * member. The schema at 1.2.213 is built once for the class and every test seeds and migrates its own copy on the
 * server of the application's database (see ScratchDatabases), so the database the application runs on is never
 * touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
@DisplayName("V1_2_217 policy owner from role to member")
class CompliancePolicyOwnerMigrationIT extends ObaIntegrationTest {

    // The schema before the owner becomes a member.
    private static final String BEFORE = "1.2.213";

    // The migration under test.
    private static final String AFTER = "1.2.217";

    // The template database at BEFORE, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

    // Spaces the membership join times, so the earliest member is the one created first.
    private int joinDay;

    // Builds the template database at the schema before the migration.
    @BeforeAll
    static void createTemplate(@Autowired DataSourceProperties dataSource) throws SQLException {
        databases = ScratchDatabases.migratedTo(dataSource, BEFORE);
    }

    // Drops the template database.
    @AfterAll
    static void dropTemplate() throws SQLException {
        // The template exists only when the class set-up got that far.
        if (databases != null) {
            databases.close();
        }
    }

    // Copies the template for one test and connects to the copy.
    @BeforeEach
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
        joinDay = 0;
    }

    // Drops the copy of the test.
    @AfterEach
    void dropScratchDatabase() throws SQLException {
        // The copy exists only when the test set-up got that far.
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    // Stores an active organization.
    private UUID anOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id, "org " + id);
        return id;
    }

    // Stores a user and its membership of the organization, joined one day after the membership stored before it.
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

    // Stores a policy with the given owner role and text, live or soft deleted.
    private UUID aPolicy(UUID organizationId, int number, String ownerRole, String body, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.compliance_policies (id, organization_id, number, key, title, owner_role, body, "
                + "version, deleted) VALUES (?, ?, ?, ?, 'Access policy', ?, ?, 3, ?)",
                id, organizationId, number, "KPOL-" + number, ownerRole, body, deleted);
        return id;
    }

    // Reads one column of a policy after the migration.
    private <T> T theColumnOf(UUID policyId, String column, Class<T> type) {
        return jdbc.queryForObject("SELECT " + column + " FROM kazan.compliance_policies WHERE id = ?", type, policyId);
    }

    // Lists the columns of the policy table.
    private List<String> thePolicyColumns() {
        return jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_schema = 'kazan' "
                + "AND table_name = 'compliance_policies'", String.class);
    }

    // Checks that every policy, soft deleted ones included, gets the earliest joined active, live OWNER.
    @Test
    @DisplayName("Every policy, soft deleted ones included, gets the earliest joined active, live OWNER")
    void policies_getTheEarliestActiveLiveOwner() {
        // Arrange
        // Earlier members that may not be picked: a disabled OWNER, a removed OWNER and an ADMIN.
        UUID organizationId = anOrganization();
        aMember(organizationId, "OWNER", "DISABLED", false);
        aMember(organizationId, "OWNER", "ACTIVE", true);
        aMember(organizationId, "ADMIN", "ACTIVE", false);
        // The first active, live OWNER, and one who joined after.
        UUID firstOwner = aMember(organizationId, "OWNER", "ACTIVE", false);
        aMember(organizationId, "OWNER", "ACTIVE", false);
        // A live and a soft deleted policy.
        UUID livePolicy = aPolicy(organizationId, 1, "CISO", "Text", false);
        UUID deletedPolicy = aPolicy(organizationId, 2, "CISO", "Text", true);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: both are owned by the first active, live OWNER.
        assertThat(theColumnOf(livePolicy, "owner_id", UUID.class)).isEqualTo(firstOwner);
        assertThat(theColumnOf(deletedPolicy, "owner_id", UUID.class)).isEqualTo(firstOwner);
    }

    // Checks that the owner role is appended to a text that lacks it and a text that names it stays as it was.
    @Test
    @DisplayName("The owner role is appended to a text that lacks it, case ignored, and the version stays")
    void ownerRole_isKeptInTheTextOnlyWhenMissing() {
        // Arrange: one policy whose text lacks its role and one whose text names it in another case.
        UUID organizationId = anOrganization();
        aMember(organizationId, "OWNER", "ACTIVE", false);
        UUID withoutRole = aPolicy(organizationId, 1, "CISO", "## Purpose", false);
        UUID withRole = aPolicy(organizationId, 2, "CISO", "**Owner:** ciso", false);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: only the text without the role got it as a last paragraph.
        assertThat(theColumnOf(withoutRole, "body", String.class))
                .isEqualTo("## Purpose\n\nOwner role before owners were members: CISO");
        assertThat(theColumnOf(withRole, "body", String.class)).isEqualTo("**Owner:** ciso");
        // Assert: the version is unchanged.
        assertThat(theColumnOf(withoutRole, "version", Long.class)).isEqualTo(3L);
    }

    // Checks that policies without an active, live OWNER stop the migration, naming the organization.
    @Test
    @DisplayName("An organization with policies but no active, live OWNER stops the migration, naming it")
    void policiesWithoutOwner_failsNamingTheOrganization() {
        // Arrange: an organization whose only OWNER is disabled, with a policy.
        UUID organizationId = anOrganization();
        aMember(organizationId, "OWNER", "DISABLED", false);
        aMember(organizationId, "ADMIN", "ACTIVE", false);
        UUID policy = aPolicy(organizationId, 1, "CISO", "Text", false);

        // Act and Assert: the migration fails with a message that names the organization.
        assertThatThrownBy(() -> databases.migrate(scratchName, AFTER))
                .isInstanceOf(FlywayException.class)
                .hasMessageContaining(organizationId.toString());
        // Assert: the migration rolled back, so the owner role and the text are as they were.
        assertThat(thePolicyColumns()).contains("owner_role").doesNotContain("owner_id");
        assertThat(theColumnOf(policy, "body", String.class)).isEqualTo("Text");
    }

    // Checks that owner_id replaced owner_role, the owner index exists and a policy without an owner is refused.
    @Test
    @DisplayName("owner_role is gone, the owner index exists and a policy without an owner is refused")
    void migration_replacesTheColumnAndRequiresAnOwner() {
        // Arrange: an organization with an active OWNER.
        UUID organizationId = anOrganization();
        aMember(organizationId, "OWNER", "ACTIVE", false);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: owner_id replaced owner_role and the owner index exists.
        assertThat(thePolicyColumns()).contains("owner_id").doesNotContain("owner_role");
        List<String> indexes = jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'kazan' "
                + "AND tablename = 'compliance_policies'", String.class);
        assertThat(indexes).contains("compliance_policies_organization_id_owner_id_idx");
        // Assert: a policy without an owner is refused.
        assertThatThrownBy(() -> jdbc.update("INSERT INTO kazan.compliance_policies (organization_id, number, key, "
                + "title, body) VALUES (?, 1, 'KPOL-01', 'Access policy', 'Text')", organizationId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("owner_id");
    }
}
