package com.korur.oba.apps.otak.fact.integration;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves the constraints, defaults and delete rules of the two fact tables against the migrated PostgreSQL schema.
 *
 * Bigger picture:
 * Uses plain SQL, so no application code can hide a gap in the schema.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class FactMigrationIT extends ObaIntegrationTest {

    private static final String MOMENT = "2026-01-15T09:00:00Z";
    private static final String KEY = "SAMPLE-KEY-A";
    private static final String INSERT_FACT = "INSERT INTO otak.facts (id, organization_id, key) VALUES (?, ?, ?)";
    private static final String INSERT_VERSION = """
            INSERT INTO otak.fact_versions (id, fact_id, organization_id, version_number, text, source, end_date,
                visibility, status, approved_at, retired_at)
            VALUES (?, ?, ?, ?, 'Sample text', 'Sample source', DATE '2030-12-31', 'INTERNAL'::otak_fact_visibility_enum,
                ?::otak_fact_status_enum, ?::timestamptz, ?::timestamptz)
            """;

    // A stored fact and the organization it belongs to.
    private record SampleFact(UUID id, UUID organizationId) {
    }

    private SampleFact insertFact(UUID organizationId, String key) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(INSERT_FACT, id, organizationId, key);
        return new SampleFact(id, organizationId);
    }

    private UUID insertVersion(SampleFact fact, int number, FactStatus status, String approvedAt, String retiredAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(INSERT_VERSION, id, fact.id(), fact.organizationId(), number, status.name(), approvedAt,
                retiredAt);
        return id;
    }

    private void assertRefused(ThrowingCallable write, String reason) {
        assertThatThrownBy(write)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(reason);
    }

    @Nested
    @DisplayName("Keeping keys, version numbers and open states unique")
    class Uniqueness {

        @Test
        @DisplayName("A key exists only once in an organization")
        void sameKeyTwiceInOneOrganization_isRefused() {
            // Arrange: an organization that already has the key
            UUID organizationId = createOrganization().getId();
            insertFact(organizationId, KEY);

            // Act and Assert: the second fact with that key is refused
            assertRefused(() -> insertFact(organizationId, KEY), "facts_organization_id_key_uk");
        }

        @Test
        @DisplayName("Two organizations may use the same key")
        void sameKeyInTwoOrganizations_isAccepted() {
            // Arrange: two organizations
            UUID first = createOrganization().getId();
            UUID second = createOrganization().getId();

            // Act: both store the key
            insertFact(first, KEY);
            insertFact(second, KEY);

            // Assert: both facts exist
            assertThat(count("SELECT count(*) FROM otak.facts WHERE organization_id IN (?, ?)", first, second))
                    .isEqualTo(2L);
        }

        @Test
        @DisplayName("A version number is used only once per fact")
        void sameVersionNumberTwiceInOneFact_isRefused() {
            // Arrange: a fact with version 1
            SampleFact fact = insertFact(createOrganization().getId(), KEY);
            insertVersion(fact, 1, FactStatus.RETIRED, null, MOMENT);

            // Act and Assert: another version 1 is refused
            assertRefused(() -> insertVersion(fact, 1, FactStatus.RETIRED, null, MOMENT),
                    "fact_versions_fact_id_version_number_uk");
        }

        @ParameterizedTest
        @CsvSource({"APPROVED, 2026-01-15T09:00:00Z, fact_versions_fact_id_approved_uk",
                "PROPOSED, , fact_versions_fact_id_proposed_uk"})
        @DisplayName("A fact has at most one approved and at most one proposed version")
        void secondVersionInTheSameOpenState_isRefused(FactStatus status, String approvedAt, String index) {
            // Arrange: a fact that already has a version in the state
            SampleFact fact = insertFact(createOrganization().getId(), KEY);
            insertVersion(fact, 1, status, approvedAt, null);

            // Act and Assert: a second one is refused
            assertRefused(() -> insertVersion(fact, 2, status, approvedAt, null), index);
        }

        @Test
        @DisplayName("An approved, a proposed and two retired versions stand side by side")
        void oneApprovedOneProposedAndTwoRetired_isAccepted() {
            // Arrange: a fact without versions
            SampleFact fact = insertFact(createOrganization().getId(), KEY);

            // Act: store the four versions
            insertVersion(fact, 1, FactStatus.RETIRED, MOMENT, MOMENT);
            insertVersion(fact, 2, FactStatus.RETIRED, null, MOMENT);
            insertVersion(fact, 3, FactStatus.APPROVED, MOMENT, null);
            insertVersion(fact, 4, FactStatus.PROPOSED, null, null);

            // Assert: all of them are stored
            assertThat(count("SELECT count(*) FROM otak.fact_versions WHERE fact_id = ?", fact.id())).isEqualTo(4L);
        }

        @Test
        @DisplayName("A fact's id and organization are unique together, as the target of the version's foreign key")
        void factIdAndOrganization_haveAUniqueConstraint() {
            // Arrange: a second row with both values would fail on the primary key first, so the catalog is read
            String sql = """
                    SELECT string_agg(a.attname, ',' ORDER BY k.position)
                    FROM pg_constraint c
                    CROSS JOIN LATERAL unnest(c.conkey) WITH ORDINALITY AS k(attnum, position)
                    JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.attnum
                    WHERE c.conname = 'facts_id_organization_id_uk' AND c.contype = 'u'
                        AND c.conrelid = 'otak.facts'::regclass
                    """;

            // Act: read the columns of the unique constraint
            String columns = jdbcTemplate.queryForObject(sql, String.class);

            // Assert: it covers both columns
            assertThat(columns).isEqualTo("id,organization_id");
        }
    }

    @Nested
    @DisplayName("Refusing malformed keys, numbers and content")
    class Content {

        @ParameterizedTest
        @ValueSource(strings = {"sample-key", "", "-SAMPLE", "SAMPLE-", "SAMPLE--KEY", "SAMPLE KEY", "SAMPLE-KEY\n",
                "SAMPL\u00c9"})
        @DisplayName("A key is upper-case ASCII letters and digits in groups joined by single hyphens")
        void malformedKey_isRefused(String key) {
            // Arrange: an organization
            UUID organizationId = createOrganization().getId();

            // Act and Assert: the key is refused
            assertRefused(() -> insertFact(organizationId, key), "facts_key_ck");
        }

        @Test
        @DisplayName("A key holds up to 100 characters")
        void keyLength_isLimitedTo100() {
            // Arrange: an organization
            UUID organizationId = createOrganization().getId();

            // Act: store the longest key
            insertFact(organizationId, "A".repeat(100));

            // Assert: it is stored and one character more is refused by the column type
            assertThat(count("SELECT count(*) FROM otak.facts WHERE organization_id = ?", organizationId))
                    .isEqualTo(1L);
            assertRefused(() -> insertFact(organizationId, "B".repeat(101)),
                    "value too long for type character varying(100)");
        }

        @Test
        @DisplayName("The version counter is never negative")
        void negativeLatestVersionNumber_isRefused() {
            // Arrange: a fact
            SampleFact fact = insertFact(createOrganization().getId(), KEY);

            // Act and Assert: a negative counter is refused
            assertRefused(() -> jdbcTemplate.update("UPDATE otak.facts SET latest_version_number = -1 WHERE id = ?",
                    fact.id()), "facts_latest_version_number_ck");
        }

        @Test
        @DisplayName("Version numbers start at 1")
        void versionNumberZero_isRefused() {
            // Arrange: a fact
            SampleFact fact = insertFact(createOrganization().getId(), KEY);

            // Act and Assert: version 0 is refused
            assertRefused(() -> insertVersion(fact, 0, FactStatus.PROPOSED, null, null),
                    "fact_versions_version_number_ck");
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 4001})
        @DisplayName("A text is neither empty nor longer than 4000 characters")
        void textOutsideItsLength_isRefused(int length) {
            // Arrange: a stored version
            SampleFact fact = insertFact(createOrganization().getId(), KEY);
            UUID versionId = insertVersion(fact, 1, FactStatus.PROPOSED, null, null);

            // Act and Assert: the text is refused
            assertRefused(() -> jdbcTemplate.update("UPDATE otak.fact_versions SET text = ? WHERE id = ?",
                    "a".repeat(length), versionId), "fact_versions_text_ck");
        }

        @ParameterizedTest
        @ValueSource(ints = {1, 4000})
        @DisplayName("A text of 1 up to 4000 characters is kept")
        void textAtItsLimits_isAccepted(int length) {
            // Arrange: a stored version
            SampleFact fact = insertFact(createOrganization().getId(), KEY);
            UUID versionId = insertVersion(fact, 1, FactStatus.PROPOSED, null, null);

            // Act: store a text of that length
            jdbcTemplate.update("UPDATE otak.fact_versions SET text = ? WHERE id = ?", "a".repeat(length), versionId);

            // Assert: the whole text is stored
            assertThat(count("SELECT char_length(text) FROM otak.fact_versions WHERE id = ?", versionId))
                    .isEqualTo(length);
        }

        @ParameterizedTest
        @CsvSource({"0, fact_versions_source_ck", "501, value too long for type character varying(500)"})
        @DisplayName("A source is neither empty nor longer than 500 characters")
        void sourceOutsideItsLength_isRefused(int length, String reason) {
            // Arrange: a stored version
            SampleFact fact = insertFact(createOrganization().getId(), KEY);
            UUID versionId = insertVersion(fact, 1, FactStatus.PROPOSED, null, null);

            // Act and Assert: the source is refused
            assertRefused(() -> jdbcTemplate.update("UPDATE otak.fact_versions SET source = ? WHERE id = ?",
                    "a".repeat(length), versionId), reason);
        }
    }

    @Nested
    @DisplayName("Matching the decision moments to the state")
    class StatusDates {

        @ParameterizedTest
        @CsvSource({"PROPOSED, 2026-01-15T09:00:00Z, ", "PROPOSED, , 2026-01-15T09:00:00Z", "APPROVED, , ",
                "APPROVED, 2026-01-15T09:00:00Z, 2026-01-15T09:00:00Z", "RETIRED, , ",
                "RETIRED, 2026-01-15T09:00:00Z, "})
        @DisplayName("A state with a missing or a surplus moment is refused")
        void momentsThatContradictTheState_areRefused(FactStatus status, String approvedAt, String retiredAt) {
            // Arrange: a fact
            SampleFact fact = insertFact(createOrganization().getId(), KEY);

            // Act and Assert: the version is refused
            assertRefused(() -> insertVersion(fact, 1, status, approvedAt, retiredAt),
                    "fact_versions_status_dates_ck");
        }

        @ParameterizedTest
        @CsvSource({"2026-01-15T09:00:00Z", ","})
        @DisplayName("A retired version may or may not have been approved before")
        void retiredWithOrWithoutApproval_isAccepted(String approvedAt) {
            // Arrange: a fact
            SampleFact fact = insertFact(createOrganization().getId(), KEY);

            // Act: store a retired version
            UUID versionId = insertVersion(fact, 1, FactStatus.RETIRED, approvedAt, MOMENT);

            // Assert: it is stored
            assertThat(count("SELECT count(*) FROM otak.fact_versions WHERE id = ?", versionId)).isEqualTo(1L);
        }
    }

    @Nested
    @DisplayName("Referring only to existing rows of the same organization")
    class References {

        @Test
        @DisplayName("A version cannot belong to a fact of another organization")
        void versionOfAnotherOrganizationThanItsFact_isRefused() {
            // Arrange: a fact and a second organization
            SampleFact fact = insertFact(createOrganization().getId(), KEY);
            SampleFact foreign = new SampleFact(fact.id(), createOrganization().getId());

            // Act and Assert: the version is refused
            assertRefused(() -> insertVersion(foreign, 1, FactStatus.PROPOSED, null, null),
                    "fact_versions_fact_id_organization_id_fk");
        }

        @Test
        @DisplayName("A fact belongs to an existing organization")
        void unknownOrganization_isRefused() {
            // Arrange: an id no organization has
            UUID unknown = UUID.randomUUID();

            // Act and Assert: the fact is refused
            assertRefused(() -> insertFact(unknown, KEY), "facts_organization_id_fk");
        }

        @ParameterizedTest
        @ValueSource(strings = {"owner_user_id", "proposed_by_user_id", "approved_by_user_id", "retired_by_user_id"})
        @DisplayName("A version names only existing users")
        void unknownUser_isRefused(String column) {
            // Arrange: a stored version
            SampleFact fact = insertFact(createOrganization().getId(), KEY);
            UUID versionId = insertVersion(fact, 1, FactStatus.PROPOSED, null, null);

            // Act and Assert: an id no user has is refused
            assertRefused(() -> jdbcTemplate.update("UPDATE otak.fact_versions SET " + column + " = ? WHERE id = ?",
                    UUID.randomUUID(), versionId), "fact_versions_" + column + "_fk");
        }
    }

    @Nested
    @DisplayName("Defining the states, visibilities and defaults")
    class TypesAndDefaults {

        @Test
        @DisplayName("The database orders the states and visibilities as the application does")
        void enumTypes_haveTheOrderOfTheJavaEnums() {
            // Arrange: the Java names in their declared order
            List<String> statuses = new ArrayList<>();
            for (FactStatus status : FactStatus.values()) {
                statuses.add(status.name());
            }
            List<String> visibilities = new ArrayList<>();
            for (FactVisibility visibility : FactVisibility.values()) {
                visibilities.add(visibility.name());
            }

            // Act: read the labels of both database types
            List<String> storedStatuses = jdbcTemplate.queryForList(
                    "SELECT unnest(enum_range(NULL::otak_fact_status_enum))::text", String.class);
            List<String> storedVisibilities = jdbcTemplate.queryForList(
                    "SELECT unnest(enum_range(NULL::otak_fact_visibility_enum))::text", String.class);

            // Assert: both orders are equal
            assertThat(storedStatuses).containsExactlyElementsOf(statuses);
            assertThat(storedVisibilities).containsExactlyElementsOf(visibilities);
        }

        @Test
        @DisplayName("A new fact needs only its organization and key")
        void factWithOnlyOrganizationAndKey_getsItsDefaults() {
            // Arrange: an organization
            UUID organizationId = createOrganization().getId();

            // Act: insert without any other column
            jdbcTemplate.update("INSERT INTO otak.facts (organization_id, key) VALUES (?, ?)", organizationId, KEY);

            // Assert: the id, the counter and both audit moments are filled
            assertThat(count("SELECT count(*) FROM otak.facts WHERE organization_id = ? AND id IS NOT NULL "
                    + "AND latest_version_number = 0 AND created_at IS NOT NULL AND updated_at IS NOT NULL",
                    organizationId)).isEqualTo(1L);
        }
    }

    @Nested
    @DisplayName("Deleting organizations, facts and users")
    class DeleteRules {

        @Test
        @DisplayName("Deleting an organization removes its facts and versions and leaves those of another")
        void deleteOrganization_removesOnlyItsFactsAndVersions() {
            // Arrange: the same fact in two organizations
            SampleFact deleted = insertFact(createOrganization().getId(), KEY);
            SampleFact kept = insertFact(createOrganization().getId(), KEY);
            insertVersion(deleted, 1, FactStatus.PROPOSED, null, null);
            insertVersion(kept, 1, FactStatus.PROPOSED, null, null);

            // Act: delete one organization
            jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", deleted.organizationId());

            // Assert: only the rows of the other organization remain
            assertThat(count("SELECT count(*) FROM otak.facts WHERE id = ?", deleted.id())).isZero();
            assertThat(count("SELECT count(*) FROM otak.fact_versions WHERE fact_id = ?", deleted.id())).isZero();
            assertThat(count("SELECT count(*) FROM otak.facts WHERE id = ?", kept.id())).isEqualTo(1L);
            assertThat(count("SELECT count(*) FROM otak.fact_versions WHERE fact_id = ?", kept.id())).isEqualTo(1L);
        }

        @Test
        @DisplayName("Deleting a fact removes its versions")
        void deleteFact_removesItsVersions() {
            // Arrange: a fact with a version
            SampleFact fact = insertFact(createOrganization().getId(), KEY);
            insertVersion(fact, 1, FactStatus.APPROVED, MOMENT, null);

            // Act: delete the fact
            jdbcTemplate.update("DELETE FROM otak.facts WHERE id = ?", fact.id());

            // Assert: no version is left
            assertThat(count("SELECT count(*) FROM otak.fact_versions WHERE fact_id = ?", fact.id())).isZero();
        }

        @ParameterizedTest
        @CsvSource({"APPROVED, ", "RETIRED, 2026-01-15T09:00:00Z"})
        @DisplayName("Deleting a user clears every reference to that user and keeps the version")
        void deleteUser_clearsTheFourUserColumnsAndKeepsTheRest(FactStatus status, String retiredAt) {
            // Arrange: a version that names one user in all four places
            SampleFact fact = insertFact(createOrganization().getId(), KEY);
            UUID versionId = insertVersion(fact, 1, status, MOMENT, retiredAt);
            User user = createUser();
            jdbcTemplate.update("UPDATE otak.fact_versions SET owner_user_id = ?, proposed_by_user_id = ?, "
                            + "approved_by_user_id = ?, retired_by_user_id = ? WHERE id = ?",
                    user.getId(), user.getId(), user.getId(), user.getId(), versionId);
            Map<String, Object> expected = jdbcTemplate.queryForMap(
                    "SELECT * FROM otak.fact_versions WHERE id = ?", versionId);
            expected.put("owner_user_id", null);
            expected.put("proposed_by_user_id", null);
            expected.put("approved_by_user_id", null);
            expected.put("retired_by_user_id", null);

            // Act: delete the user
            jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", user.getId());

            // Assert: only the four user columns changed
            assertThat(jdbcTemplate.queryForMap("SELECT * FROM otak.fact_versions WHERE id = ?", versionId))
                    .isEqualTo(expected);
        }
    }
}
