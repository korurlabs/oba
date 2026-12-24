package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves V1_2_292 on a scratch database: an organization without a live space gets one named after it, with
 * its Everyone group and its live agents as readers; an organization that has a space keeps it as it is; every
 * general channel without a space moves into the first live space of its organization, after the channels
 * already there and in creation order; purpose channels, direct conversations and placed channels stay where
 * they are; and a second run changes nothing.
 *
 * Bigger picture:
 * From this migration on a channel is read through its space, so the backfill must neither lose a reader nor
 * add one, and must never put a channel into the space of another organization. The schema at 1.2.291.1 is
 * built once for the class and every test migrates its own copy (see {@link ScratchDatabases}), so the
 * database the application runs on is never touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("V1_2_292 default chat space backfill")
class ChatDefaultSpaceBackfillMigrationIT extends ObaIntegrationTest {

    // The schema before the backfill.
    private static final String BEFORE = "1.2.291.1";

    // The migration under test.
    private static final String AFTER = "1.2.292";

    // The script itself, read again for the second run.
    private static final String MIGRATION = "db/migration/V1_2_292__Kazan_Backfill_Chat_Spaces.sql";

    // The template database at BEFORE, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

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
    }

    // Drops the copy of the test.
    @AfterEach
    void dropScratchDatabase() throws SQLException {
        // The copy exists only when the test set-up got that far.
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    // Stores an organization created on the first of January 2025, with its Everyone group.
    private UUID anOrganization(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status, created_at) "
                + "VALUES (?, ?, 'ACTIVE', make_timestamptz(2025, 1, 1, 0, 0, 0, 'UTC'))", id, name);
        jdbc.update("INSERT INTO shrine.organization_groups (organization_id, name, type) "
                + "VALUES (?, 'Everyone', 'EVERYONE')", id);
        return id;
    }

    // Stores a person who is a live member of the organization.
    private UUID aHuman(UUID organizationId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        aMembership(organizationId, id, false);
        return id;
    }

    // Stores an agent of the organization, with a live or a removed membership.
    private UUID anAgent(UUID organizationId, boolean removed) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email, first_name, kind, agent_role, agent_flow, agent_provider, "
                + "agent_organization_id) VALUES (?, ?, ?, 'AGENT', 'CYBERSECURITY_ENGINEER', 'API', 'ANTHROPIC', ?)",
                id, id + "@example.test", "agent-" + id, organizationId);
        aMembership(organizationId, id, removed);
        return id;
    }

    // Stores a membership that started on the second of January 2025.
    private void aMembership(UUID organizationId, UUID userId, boolean removed) {
        jdbc.update("INSERT INTO shrine.organization_members (id, organization_id, user_id, status, deleted, "
                + "created_at) VALUES (?, ?, ?, 'ACTIVE', ?, make_timestamptz(2025, 1, 2, 0, 0, 0, 'UTC'))",
                UUID.randomUUID(), organizationId, userId, removed);
    }

    // Stores a space of the organization at the given position, live or deleted, with no readers.
    private UUID aSpace(UUID organizationId, int position, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id, deleted) "
                + "VALUES (?, 'Existing', ?, ?, ?)", id, position, organizationId, deleted);
        return id;
    }

    // Stores a channel named Plans, created on the given day of February 2025.
    private UUID aChannel(UUID organizationId, String type, String visibility, String purpose, int day,
            boolean deleted) {
        UUID id = UUID.randomUUID();
        String directKind = null;
        // A direct conversation needs its kind.
        if ("DIRECT".equals(visibility)) {
            directKind = "GROUP";
        }
        jdbc.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, direct_kind, "
                + "organization_id, deleted, created_at) VALUES (?, 'Plans', ?, ?::kazan_chat_channel_type_enum, "
                + "?::kazan_chat_channel_purpose_enum, ?::kazan_chat_channel_visibility_enum, "
                + "?::kazan_chat_direct_kind_enum, ?, ?, make_timestamptz(2025, 2, ?, 0, 0, 0, 'UTC'))",
                id, "plans-" + id, type, purpose, visibility, directKind, organizationId, deleted, day);
        return id;
    }

    // Stores a live general text channel, created on the given day of February 2025.
    private UUID aGeneralChannel(UUID organizationId, int day) {
        return aChannel(organizationId, "TEXT", "PUBLIC", "GENERAL", day, false);
    }

    // Puts the channel into the space at the given position, in no space group.
    private void placeChannel(UUID channelId, UUID spaceId, int position) {
        jdbc.update("UPDATE kazan.chat_channels SET space_id = ?, position = ? WHERE id = ?", spaceId, position,
                channelId);
    }

    // Reads the id of the only space of the organization.
    private UUID theSpace(UUID organizationId) {
        return jdbc.queryForObject("SELECT id FROM kazan.chat_spaces WHERE organization_id = ?", UUID.class,
                organizationId);
    }

    // Counts the spaces of the organization, deleted ones included.
    private long theSpaceCount(UUID organizationId) {
        return jdbc.queryForObject("SELECT count(*) FROM kazan.chat_spaces WHERE organization_id = ?", Long.class,
                organizationId);
    }

    // Reads the space the channel is in, or null when it is in none.
    private UUID theSpaceOf(UUID channelId) {
        return jdbc.queryForObject("SELECT space_id FROM kazan.chat_channels WHERE id = ?", UUID.class, channelId);
    }

    // Reads the position of the channel.
    private int thePositionOf(UUID channelId) {
        return jdbc.queryForObject("SELECT position FROM kazan.chat_channels WHERE id = ?", Integer.class,
                channelId);
    }

    // Lists the people named on the space.
    private List<UUID> theNamedMembers(UUID spaceId) {
        return jdbc.queryForList("SELECT user_id FROM kazan.chat_space_members WHERE space_id = ?", UUID.class,
                spaceId);
    }

    // Lists every row the migration may write, as text, so that two runs can be compared.
    private List<Map<String, Object>> everyRow() {
        return jdbc.queryForList("SELECT row_to_json(s)::text AS row FROM kazan.chat_spaces s "
                + "UNION ALL SELECT row_to_json(g)::text FROM kazan.chat_space_organization_groups g "
                + "UNION ALL SELECT row_to_json(m)::text FROM kazan.chat_space_members m "
                + "UNION ALL SELECT row_to_json(c)::text FROM kazan.chat_channels c ORDER BY 1");
    }

    @Test
    @DisplayName("Every organization without a space gets exactly one")
    void organizationsWithoutSpace_getOneSpaceEach() {
        // Arrange: two organizations without a space.
        UUID first = anOrganization("First");
        UUID second = anOrganization("Second");

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: each organization has one space.
        assertThat(theSpaceCount(first)).isEqualTo(1L);
        assertThat(theSpaceCount(second)).isEqualTo(1L);
    }

    @Test
    @DisplayName("The new space is named after the organization, cut to 80 characters")
    void newSpace_isNamedAfterTheOrganization() {
        // Arrange: an organization with a name of 100 characters.
        String longName = "n".repeat(100);
        UUID organizationId = anOrganization(longName);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the space carries the first 80 characters of the name.
        assertThat(jdbc.queryForObject("SELECT name FROM kazan.chat_spaces WHERE organization_id = ?",
                String.class, organizationId)).isEqualTo(longName.substring(0, 80));
    }

    @Test
    @DisplayName("The Everyone group is assigned to the new space, dated at the organization's creation")
    void newSpace_getsTheEveryoneGroupDatedAtTheOrganization() {
        // Arrange: an organization created on the first of January 2025.
        UUID organizationId = anOrganization("First");

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the Everyone group of the organization is assigned from that day.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.chat_space_organization_groups l "
                + "JOIN shrine.organization_groups g ON g.id = l.group_id "
                + "WHERE l.space_id = ? AND g.organization_id = ? AND g.type = 'EVERYONE' "
                + "AND l.created_at = make_timestamptz(2025, 1, 1, 0, 0, 0, 'UTC')", Long.class,
                theSpace(organizationId), organizationId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("A live agent of the organization is named on the new space, dated at its membership")
    void liveAgent_isNamedOnTheNewSpace() {
        // Arrange: an organization with an agent that joined on the second of January 2025.
        UUID organizationId = anOrganization("First");
        UUID agent = anAgent(organizationId, false);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the agent is named on the space from that day.
        assertThat(theNamedMembers(theSpace(organizationId))).containsExactly(agent);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.chat_space_members WHERE user_id = ? "
                + "AND created_at = make_timestamptz(2025, 1, 2, 0, 0, 0, 'UTC')", Long.class, agent))
                .isEqualTo(1L);
    }

    @Test
    @DisplayName("A person is not named on the new space, because the Everyone group reaches them")
    void human_isNotNamedOnTheNewSpace() {
        // Arrange: an organization with one person.
        UUID organizationId = anOrganization("First");
        aHuman(organizationId);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: nobody is named on the space.
        assertThat(theNamedMembers(theSpace(organizationId))).isEmpty();
    }

    @Test
    @DisplayName("A removed agent is not named on the new space")
    void removedAgent_isNotNamedOnTheNewSpace() {
        // Arrange: an organization with an agent whose membership was removed.
        UUID organizationId = anOrganization("First");
        anAgent(organizationId, true);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: nobody is named on the space.
        assertThat(theNamedMembers(theSpace(organizationId))).isEmpty();
    }

    @Test
    @DisplayName("An agent is named only on the space of its own organization")
    void agent_isNamedOnlyOnItsOwnOrganizationsSpace() {
        // Arrange: two organizations, the first with an agent.
        UUID first = anOrganization("First");
        UUID second = anOrganization("Second");
        anAgent(first, false);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the space of the second organization names nobody.
        assertThat(theNamedMembers(theSpace(second))).isEmpty();
    }

    @Test
    @DisplayName("An organization that has a live space gets no second space and no new readers")
    void organizationWithSpace_isLeftAsItIs() {
        // Arrange: an organization with a live space without readers, and a live agent.
        UUID organizationId = anOrganization("First");
        UUID spaceId = aSpace(organizationId, 0, false);
        anAgent(organizationId, false);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the space is still the only one and still has no group and no named member.
        assertThat(theSpaceCount(organizationId)).isEqualTo(1L);
        assertThat(theNamedMembers(spaceId)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.chat_space_organization_groups "
                + "WHERE space_id = ?", Long.class, spaceId)).isEqualTo(0L);
    }

    @Test
    @DisplayName("An organization whose only space is deleted gets a new space")
    void organizationWithOnlyADeletedSpace_getsANewSpace() {
        // Arrange: an organization with a deleted space.
        UUID organizationId = anOrganization("First");
        aSpace(organizationId, 0, true);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: a live space was added next to the deleted one.
        assertThat(theSpaceCount(organizationId)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kazan.chat_spaces WHERE organization_id = ? "
                + "AND deleted = FALSE", Long.class, organizationId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("General text and voice channels move into the new space in creation order")
    void generalChannels_moveInCreationOrder() {
        // Arrange: a voice channel created after a text channel.
        UUID organizationId = anOrganization("First");
        UUID voice = aChannel(organizationId, "VOICE", "PUBLIC", "GENERAL", 2, false);
        UUID text = aGeneralChannel(organizationId, 1);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: both are in the space, the text channel first.
        UUID spaceId = theSpace(organizationId);
        assertThat(theSpaceOf(text)).isEqualTo(spaceId);
        assertThat(theSpaceOf(voice)).isEqualTo(spaceId);
        assertThat(thePositionOf(text)).isEqualTo(1);
        assertThat(thePositionOf(voice)).isEqualTo(2);
    }

    @Test
    @DisplayName("A moved channel is in no space group")
    void movedChannel_isInNoSpaceGroup() {
        // Arrange: an organization with a general channel.
        UUID organizationId = anOrganization("First");
        UUID channelId = aGeneralChannel(organizationId, 1);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel has no space group.
        assertThat(jdbc.queryForObject("SELECT space_group_id FROM kazan.chat_channels WHERE id = ?", UUID.class,
                channelId)).isNull();
    }

    @Test
    @DisplayName("A deleted general channel moves too")
    void deletedGeneralChannel_moves() {
        // Arrange: an organization with a soft-deleted general channel.
        UUID organizationId = anOrganization("First");
        UUID channelId = aChannel(organizationId, "TEXT", "PUBLIC", "GENERAL", 1, true);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel is in the space.
        assertThat(theSpaceOf(channelId)).isEqualTo(theSpace(organizationId));
    }

    @Test
    @DisplayName("A purpose channel stays outside every space")
    void purposeChannel_staysOutside() {
        // Arrange: an organization with its Updates channel.
        UUID organizationId = anOrganization("First");
        UUID channelId = aChannel(organizationId, "TEXT", "PUBLIC", "DAILY_UPDATES", 1, false);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel is in no space.
        assertThat(theSpaceOf(channelId)).isNull();
    }

    @Test
    @DisplayName("A direct conversation stays outside every space")
    void directConversation_staysOutside() {
        // Arrange: an organization with a group conversation.
        UUID organizationId = anOrganization("First");
        UUID channelId = aChannel(organizationId, "TEXT", "DIRECT", "GENERAL", 1, false);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the conversation is in no space.
        assertThat(theSpaceOf(channelId)).isNull();
    }

    @Test
    @DisplayName("A channel moves into the space of its own organization, numbered from 1 there")
    void channel_movesIntoTheSpaceOfItsOrganization() {
        // Arrange: two organizations, each with a general channel.
        UUID first = anOrganization("First");
        UUID second = anOrganization("Second");
        aGeneralChannel(first, 1);
        UUID channelId = aGeneralChannel(second, 2);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel of the second organization is first in the second organization's space.
        assertThat(theSpaceOf(channelId)).isEqualTo(theSpace(second));
        assertThat(thePositionOf(channelId)).isEqualTo(1);
    }

    @Test
    @DisplayName("A channel that is already in a space keeps its place")
    void placedChannel_keepsItsPlace() {
        // Arrange: an organization with two spaces and a channel at position 7 of the second.
        UUID organizationId = anOrganization("First");
        aSpace(organizationId, 0, false);
        UUID secondSpace = aSpace(organizationId, 1, false);
        UUID channelId = aGeneralChannel(organizationId, 1);
        placeChannel(channelId, secondSpace, 7);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel is still at position 7 of the second space.
        assertThat(theSpaceOf(channelId)).isEqualTo(secondSpace);
        assertThat(thePositionOf(channelId)).isEqualTo(7);
    }

    @Test
    @DisplayName("Channels of an organization with several spaces move into the first live one")
    void severalSpaces_channelsMoveIntoTheFirstLiveSpace() {
        // Arrange: a deleted space at position 0, live spaces at positions 2 and 1, and a general channel.
        UUID organizationId = anOrganization("First");
        aSpace(organizationId, 0, true);
        aSpace(organizationId, 2, false);
        UUID firstLive = aSpace(organizationId, 1, false);
        UUID channelId = aGeneralChannel(organizationId, 1);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the channel is in the live space at position 1.
        assertThat(theSpaceOf(channelId)).isEqualTo(firstLive);
    }

    @Test
    @DisplayName("Moved channels come after the ungrouped channels the space already holds")
    void movedChannels_comeAfterTheChannelsAlreadyThere() {
        // Arrange: a live space that holds a channel at position 4, and a channel without a space.
        UUID organizationId = anOrganization("First");
        UUID spaceId = aSpace(organizationId, 0, false);
        UUID placed = aGeneralChannel(organizationId, 1);
        placeChannel(placed, spaceId, 4);
        UUID channelId = aGeneralChannel(organizationId, 2);

        // Act: the migration runs.
        databases.migrate(scratchName, AFTER);

        // Assert: the moved channel is at position 5.
        assertThat(theSpaceOf(channelId)).isEqualTo(spaceId);
        assertThat(thePositionOf(channelId)).isEqualTo(5);
    }

    @Test
    @DisplayName("A second run changes nothing")
    void migration_isRerunSafe() throws IOException {
        // Arrange: an organization with an agent, a general and a purpose channel, after the migration ran.
        UUID organizationId = anOrganization("First");
        anAgent(organizationId, false);
        aGeneralChannel(organizationId, 1);
        aChannel(organizationId, "TEXT", "PUBLIC", "DAILY_UPDATES", 2, false);
        databases.migrate(scratchName, AFTER);
        List<Map<String, Object>> before = everyRow();

        // Act: the script runs again by hand, because Flyway applies a version once.
        jdbc.execute(new String(new ClassPathResource(MIGRATION).getInputStream().readAllBytes(),
                StandardCharsets.UTF_8));

        // Assert: every row is unchanged.
        assertThat(everyRow()).isEqualTo(before);
    }
}
