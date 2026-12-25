package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.chat.dto.projection.ChatSpaceReaderCountProjection;
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the space reader queries and the space member writes against the
 * Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The organization group rule the queries repeat (Everyone without agents,
 * live custom group members, live groups of the space's organization only)
 * cannot be checked on a mock. Starting the context also proves that the space
 * entities and the space columns of chat channels pass Hibernate's schema
 * validation. Each test creates its own organizations and users and removes
 * them in the cleanup, so a database shared with a running backend is not
 * disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
class ChatSpaceMemberRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private ChatSpaceMemberRepository chatSpaceMemberRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();
    private UUID organizationId;
    private UUID spaceId;

    @BeforeEach
    void setUp() {
        organizationId = insertOrganization();
        spaceId = insertSpace(organizationId, 0, false);
    }

    @AfterEach
    void cleanUp() {
        // Memberships hold the organization without a cascade, so they go first.
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organization_members WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
        for (UUID id : userIds) {
            jdbc.update("DELETE FROM shrine.users WHERE id = ?", id);
        }
    }

    @Nested
    @DisplayName("existsReader: whether a user reads a space")
    class ExistsReader {

        @Test
        @DisplayName("A user named on the space reads it")
        void namedMember_isReader() {
            // Arrange: Ada is an active member of the organization and named on the space.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceMember(spaceId, ada);

            // Act: ask whether Ada reads the space.
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, ada);

            // Assert: she does.
            assertThat(reader).isTrue();
        }

        @Test
        @DisplayName("Every person of the organization reads a space with the Everyone group")
        void everyoneGroup_reachesAPerson() {
            // Arrange: Ada is an active member, and the space has the organization's Everyone group.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, "EVERYONE", false));

            // Act: ask whether Ada reads the space.
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, ada);

            // Assert: she does, without being named on it.
            assertThat(reader).isTrue();
        }

        @Test
        @DisplayName("An agent does not read a space through the Everyone group")
        void everyoneGroup_skipsAnAgent() {
            // Arrange: an agent is an active member, and the space has the organization's Everyone group.
            UUID agent = insertMember(insertAgent(), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, "EVERYONE", false));

            // Act: ask whether the agent reads the space.
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, agent);

            // Assert: it does not.
            assertThat(reader).isFalse();
        }

        @Test
        @DisplayName("A live member of a custom group on the space reads it")
        void customGroupMember_isReader() {
            // Arrange: Ada is a live member of a custom group that the space has.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceGroupLink(spaceId, aCustomGroupWith(ada, false));

            // Act: ask whether Ada reads the space.
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, ada);

            // Assert: she does.
            assertThat(reader).isTrue();
        }

        @Test
        @DisplayName("A person removed from the custom group does not read the space through it")
        void deletedGroupMember_isNoReader() {
            // Arrange: Alan was removed from a custom group that the space has.
            UUID alan = insertMember(insertUser("alan"), "ACTIVE");
            insertSpaceGroupLink(spaceId, aCustomGroupWith(alan, true));

            // Act: ask whether Alan reads the space.
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, alan);

            // Assert: he does not.
            assertThat(reader).isFalse();
        }

        @Test
        @DisplayName("A person outside the custom group does not read the space through it")
        void personOutsideTheGroup_isNoReader() {
            // Arrange: Grace is an active member, but not in the custom group that the space has.
            UUID grace = insertMember(insertUser("grace"), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, "CUSTOM", false));

            // Act: ask whether Grace reads the space.
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, grace);

            // Assert: she does not.
            assertThat(reader).isFalse();
        }

        @Test
        @DisplayName("A deleted group reaches nobody")
        void deletedGroup_reachesNobody() {
            // Arrange: Ada is a live member of a deleted custom group that the space still has.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID deletedGroup = insertGroup(organizationId, "CUSTOM", true);
            insertGroupMember(deletedGroup, ada, false);
            insertSpaceGroupLink(spaceId, deletedGroup);

            // Act: ask whether Ada reads the space.
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, ada);

            // Assert: she does not.
            assertThat(reader).isFalse();
        }

        @Test
        @DisplayName("A group of another organization reaches nobody")
        void foreignGroup_reachesNobody() {
            // Arrange: Ada is an active member, and the space has the Everyone group of another organization.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(insertOrganization(), "EVERYONE", false));

            // Act: ask whether Ada reads the space.
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, ada);

            // Assert: she does not.
            assertThat(reader).isFalse();
        }

        @Test
        @DisplayName("A user with a disabled membership does not read the space")
        void disabledMembership_isNoReader() {
            // Arrange: Alan is named on the space, but his membership of the organization is disabled.
            UUID alan = insertMember(insertUser("alan"), "DISABLED");
            insertSpaceMember(spaceId, alan);

            // Act: ask whether Alan reads the space.
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, alan);

            // Assert: he does not.
            assertThat(reader).isFalse();
        }

        @Test
        @DisplayName("Nobody reads a deleted space")
        void deletedSpace_hasNoReader() {
            // Arrange: Ada is an active member named on a deleted space.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID deletedSpace = insertSpace(organizationId, 1, true);
            insertSpaceMember(deletedSpace, ada);

            // Act: ask whether Ada reads the deleted space.
            boolean reader = chatSpaceMemberRepository.existsReader(deletedSpace, ada);

            // Assert: she does not.
            assertThat(reader).isFalse();
        }
    }

    @Nested
    @DisplayName("findReaderIds: the readers of a space")
    class FindReaderIds {

        @Test
        @DisplayName("A reader who is both named and in a group is listed once")
        void namedAndGroupMember_isListedOnce() {
            // Arrange
            // Ada is named on the space and in its custom group; Grace is only in the group.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID grace = insertMember(insertUser("grace"), "ACTIVE");
            UUID groupId = aCustomGroupWith(ada, false);
            insertGroupMember(groupId, grace, false);
            insertSpaceGroupLink(spaceId, groupId);
            insertSpaceMember(spaceId, ada);
            // Alan is an active member with no link to the space.
            UUID outsider = insertMember(insertUser("alan"), "ACTIVE");

            // Act: list the readers of the space.
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(spaceId);

            // Assert: Ada and Grace, each once, and not Alan.
            assertThat(readers).containsExactlyInAnyOrder(ada, grace);
            assertThat(readers).doesNotContain(outsider);
        }

        @Test
        @DisplayName("The readers come ordered by ID")
        void readers_comeInIdOrder() {
            // Arrange: four active members are named on the space, in random ID order.
            for (String name : List.of("ada", "alan", "grace", "linus")) {
                insertSpaceMember(spaceId, insertMember(insertUser(name), "ACTIVE"));
            }

            // Act: list the readers of the space.
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(spaceId);

            // Assert: all four, in the database's UUID order, which is the order of their text form.
            assertThat(readers).hasSize(4);
            assertThat(readers).isSortedAccordingTo(Comparator.comparing(UUID::toString));
        }

        @Test
        @DisplayName("The Everyone group lists every person of the organization")
        void everyoneGroup_listsEveryPerson() {
            // Arrange: Ada and Grace are active members, and the space has the Everyone group.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID grace = insertMember(insertUser("grace"), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, "EVERYONE", false));

            // Act: list the readers of the space.
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(spaceId);

            // Assert: both are listed.
            assertThat(readers).containsExactlyInAnyOrder(ada, grace);
        }

        @Test
        @DisplayName("The Everyone group leaves agents out")
        void everyoneGroup_leavesOutAgents() {
            // Arrange: an agent is an active member, and the space has the Everyone group.
            UUID agent = insertMember(insertAgent(), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, "EVERYONE", false));

            // Act: list the readers of the space.
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(spaceId);

            // Assert: the agent is not listed.
            assertThat(readers).doesNotContain(agent);
        }

        @Test
        @DisplayName("A person removed from the custom group is not listed")
        void deletedGroupMember_isLeftOut() {
            // Arrange: Alan was removed from a custom group that the space has.
            UUID alan = insertMember(insertUser("alan"), "ACTIVE");
            insertSpaceGroupLink(spaceId, aCustomGroupWith(alan, true));

            // Act: list the readers of the space.
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(spaceId);

            // Assert: nobody is listed.
            assertThat(readers).isEmpty();
        }

        @Test
        @DisplayName("A deleted group lists nobody")
        void deletedGroup_listsNobody() {
            // Arrange: Ada is a live member of a deleted custom group that the space still has.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID deletedGroup = insertGroup(organizationId, "CUSTOM", true);
            insertGroupMember(deletedGroup, ada, false);
            insertSpaceGroupLink(spaceId, deletedGroup);

            // Act: list the readers of the space.
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(spaceId);

            // Assert: nobody is listed.
            assertThat(readers).isEmpty();
        }

        @Test
        @DisplayName("A group of another organization lists nobody")
        void foreignGroup_listsNobody() {
            // Arrange: Ada is an active member, and the space has the Everyone group of another organization.
            insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(insertOrganization(), "EVERYONE", false));

            // Act: list the readers of the space.
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(spaceId);

            // Assert: nobody is listed.
            assertThat(readers).isEmpty();
        }

        @Test
        @DisplayName("A user with a disabled membership is not listed")
        void disabledMembership_isLeftOut() {
            // Arrange: Alan is named on the space, but his membership of the organization is disabled.
            UUID alan = insertMember(insertUser("alan"), "DISABLED");
            insertSpaceMember(spaceId, alan);

            // Act: list the readers of the space.
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(spaceId);

            // Assert: nobody is listed.
            assertThat(readers).isEmpty();
        }

        @Test
        @DisplayName("A deleted space has no readers")
        void deletedSpace_hasNoReaders() {
            // Arrange: Ada is named on a deleted space that also has the Everyone group.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID deletedSpace = insertSpace(organizationId, 1, true);
            insertSpaceMember(deletedSpace, ada);
            insertSpaceGroupLink(deletedSpace, insertGroup(organizationId, "EVERYONE", false));

            // Act: list the readers of the deleted space.
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(deletedSpace);

            // Assert: nobody is listed.
            assertThat(readers).isEmpty();
        }
    }

    @Nested
    @DisplayName("findSpaceIdsByReader: the spaces a user reads")
    class FindSpaceIdsByReader {

        @Test
        @DisplayName("The spaces a user reads by name or through the Everyone group come in the organization's order")
        void readSpaces_comeInTheOrganizationsOrder() {
            // Arrange
            // Ada is named on the space at position 0.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceMember(spaceId, ada);
            // A space before it, at position -1, has the Everyone group.
            UUID first = insertSpace(organizationId, -1, false);
            insertSpaceGroupLink(first, insertGroup(organizationId, "EVERYONE", false));

            // Act: list the spaces Ada reads.
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, ada);

            // Assert: both spaces, the one at position -1 first.
            assertThat(spaces).containsExactly(first, spaceId);
        }

        @Test
        @DisplayName("A space the user has no link to is not listed")
        void unlinkedSpace_isLeftOut() {
            // Arrange: Ada is an active member, and the organization has a space she is not linked to.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");

            // Act: list the spaces Ada reads.
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, ada);

            // Assert: no space is listed.
            assertThat(spaces).isEmpty();
        }

        @Test
        @DisplayName("A deleted space is not listed")
        void deletedSpace_isLeftOut() {
            // Arrange: Ada is named only on a deleted space.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceMember(insertSpace(organizationId, 1, true), ada);

            // Act: list the spaces Ada reads.
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, ada);

            // Assert: no space is listed.
            assertThat(spaces).isEmpty();
        }

        @Test
        @DisplayName("An agent does not read a space through the Everyone group")
        void everyoneGroup_skipsAnAgent() {
            // Arrange: an agent is an active member, and the space has the Everyone group.
            UUID agent = insertMember(insertAgent(), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, "EVERYONE", false));

            // Act: list the spaces the agent reads.
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, agent);

            // Assert: no space is listed.
            assertThat(spaces).isEmpty();
        }

        @Test
        @DisplayName("A live member of a custom group reads the spaces of that group")
        void customGroupMember_readsTheGroupsSpace() {
            // Arrange: Ada is a live member of a custom group that the space has.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceGroupLink(spaceId, aCustomGroupWith(ada, false));

            // Act: list the spaces Ada reads.
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, ada);

            // Assert: the space is listed.
            assertThat(spaces).containsExactly(spaceId);
        }

        @Test
        @DisplayName("A person removed from the custom group does not read its spaces")
        void deletedGroupMember_readsNoSpace() {
            // Arrange: Alan was removed from a custom group that the space has.
            UUID alan = insertMember(insertUser("alan"), "ACTIVE");
            insertSpaceGroupLink(spaceId, aCustomGroupWith(alan, true));

            // Act: list the spaces Alan reads.
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, alan);

            // Assert: no space is listed.
            assertThat(spaces).isEmpty();
        }

        @Test
        @DisplayName("A deleted group gives access to no space")
        void deletedGroup_givesNoSpace() {
            // Arrange: Ada is a live member of a deleted custom group that the space still has.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID deletedGroup = insertGroup(organizationId, "CUSTOM", true);
            insertGroupMember(deletedGroup, ada, false);
            insertSpaceGroupLink(spaceId, deletedGroup);

            // Act: list the spaces Ada reads.
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, ada);

            // Assert: no space is listed.
            assertThat(spaces).isEmpty();
        }

        @Test
        @DisplayName("A group of another organization gives access to no space")
        void foreignGroup_givesNoSpace() {
            // Arrange: Ada is an active member, and the space has the Everyone group of another organization.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(insertOrganization(), "EVERYONE", false));

            // Act: list the spaces Ada reads.
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, ada);

            // Assert: no space is listed.
            assertThat(spaces).isEmpty();
        }

        @Test
        @DisplayName("A user with a disabled membership reads no space")
        void disabledMembership_readsNoSpace() {
            // Arrange: Alan is named on the space, but his membership of the organization is disabled.
            UUID alan = insertMember(insertUser("alan"), "DISABLED");
            insertSpaceMember(spaceId, alan);

            // Act: list the spaces Alan reads.
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, alan);

            // Assert: no space is listed.
            assertThat(spaces).isEmpty();
        }
    }

    @Nested
    @DisplayName("countReadersBySpaces: the reader count of each space")
    class CountReadersBySpaces {

        @Test
        @DisplayName("A reader who is both named and in a group counts once")
        void namedAndGroupMember_countsOnce() {
            // Arrange
            // Ada is named on the space and in its custom group; Grace is only in the group.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID grace = insertMember(insertUser("grace"), "ACTIVE");
            UUID groupId = aCustomGroupWith(ada, false);
            insertGroupMember(groupId, grace, false);
            insertSpaceGroupLink(spaceId, groupId);
            insertSpaceMember(spaceId, ada);
            // Alan is an active member with no link to the space.
            insertMember(insertUser("alan"), "ACTIVE");

            // Act: count the readers of the space.
            List<ChatSpaceReaderCountProjection> counts = chatSpaceMemberRepository.countReadersBySpaces(
                    List.of(spaceId));

            // Assert: Ada and Grace, each once, and not Alan.
            assertThat(counts)
                    .extracting(ChatSpaceReaderCountProjection::getSpaceId,
                            ChatSpaceReaderCountProjection::getReaderCount)
                    .containsExactly(tuple(spaceId, 2L));
        }

        @Test
        @DisplayName("The Everyone group leaves agents out")
        void everyoneGroup_leavesOutAgents() {
            // Arrange: Ada and an agent are active members, and the space has the Everyone group.
            insertMember(insertUser("ada"), "ACTIVE");
            insertMember(insertAgent(), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, "EVERYONE", false));

            // Act: count the readers of the space.
            List<ChatSpaceReaderCountProjection> counts = chatSpaceMemberRepository.countReadersBySpaces(
                    List.of(spaceId));

            // Assert: only Ada counts.
            assertThat(counts)
                    .extracting(ChatSpaceReaderCountProjection::getSpaceId,
                            ChatSpaceReaderCountProjection::getReaderCount)
                    .containsExactly(tuple(spaceId, 1L));
        }

        @Test
        @DisplayName("A person removed from the custom group does not count")
        void deletedGroupMember_doesNotCount() {
            // Arrange: Ada is named on the space; Alan was removed from a custom group that the space has.
            insertSpaceMember(spaceId, insertMember(insertUser("ada"), "ACTIVE"));
            UUID alan = insertMember(insertUser("alan"), "ACTIVE");
            insertSpaceGroupLink(spaceId, aCustomGroupWith(alan, true));

            // Act: count the readers of the space.
            List<ChatSpaceReaderCountProjection> counts = chatSpaceMemberRepository.countReadersBySpaces(
                    List.of(spaceId));

            // Assert: only Ada counts.
            assertThat(counts)
                    .extracting(ChatSpaceReaderCountProjection::getSpaceId,
                            ChatSpaceReaderCountProjection::getReaderCount)
                    .containsExactly(tuple(spaceId, 1L));
        }

        @Test
        @DisplayName("The members of a deleted group do not count")
        void deletedGroup_countsNobody() {
            // Arrange: Ada is named on the space; Grace is a live member of a deleted group that the space still has.
            insertSpaceMember(spaceId, insertMember(insertUser("ada"), "ACTIVE"));
            UUID grace = insertMember(insertUser("grace"), "ACTIVE");
            UUID deletedGroup = insertGroup(organizationId, "CUSTOM", true);
            insertGroupMember(deletedGroup, grace, false);
            insertSpaceGroupLink(spaceId, deletedGroup);

            // Act: count the readers of the space.
            List<ChatSpaceReaderCountProjection> counts = chatSpaceMemberRepository.countReadersBySpaces(
                    List.of(spaceId));

            // Assert: only Ada counts.
            assertThat(counts)
                    .extracting(ChatSpaceReaderCountProjection::getSpaceId,
                            ChatSpaceReaderCountProjection::getReaderCount)
                    .containsExactly(tuple(spaceId, 1L));
        }

        @Test
        @DisplayName("A group of another organization counts nobody")
        void foreignGroup_countsNobody() {
            // Arrange: Ada is named on the space; Grace is an active member, and the space has the Everyone group
            // of another organization.
            insertSpaceMember(spaceId, insertMember(insertUser("ada"), "ACTIVE"));
            insertMember(insertUser("grace"), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(insertOrganization(), "EVERYONE", false));

            // Act: count the readers of the space.
            List<ChatSpaceReaderCountProjection> counts = chatSpaceMemberRepository.countReadersBySpaces(
                    List.of(spaceId));

            // Assert: only Ada counts.
            assertThat(counts)
                    .extracting(ChatSpaceReaderCountProjection::getSpaceId,
                            ChatSpaceReaderCountProjection::getReaderCount)
                    .containsExactly(tuple(spaceId, 1L));
        }

        @Test
        @DisplayName("A user with a disabled membership does not count")
        void disabledMembership_doesNotCount() {
            // Arrange: Ada and Alan are named on the space, but Alan's membership of the organization is disabled.
            insertSpaceMember(spaceId, insertMember(insertUser("ada"), "ACTIVE"));
            insertSpaceMember(spaceId, insertMember(insertUser("alan"), "DISABLED"));

            // Act: count the readers of the space.
            List<ChatSpaceReaderCountProjection> counts = chatSpaceMemberRepository.countReadersBySpaces(
                    List.of(spaceId));

            // Assert: only Ada counts.
            assertThat(counts)
                    .extracting(ChatSpaceReaderCountProjection::getSpaceId,
                            ChatSpaceReaderCountProjection::getReaderCount)
                    .containsExactly(tuple(spaceId, 1L));
        }

        @Test
        @DisplayName("Two spaces in one call get their own counts")
        void twoSpaces_getTheirOwnCounts() {
            // Arrange
            // Ada is named on the space.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceMember(spaceId, ada);
            // A second space has the Everyone group, which reaches Ada and Grace.
            insertMember(insertUser("grace"), "ACTIVE");
            UUID second = insertSpace(organizationId, 1, false);
            insertSpaceGroupLink(second, insertGroup(organizationId, "EVERYONE", false));

            // Act: count the readers of both spaces in one call.
            List<ChatSpaceReaderCountProjection> counts = chatSpaceMemberRepository.countReadersBySpaces(
                    List.of(spaceId, second));

            // Assert: one reader for the first space, two for the second.
            assertThat(counts)
                    .extracting(ChatSpaceReaderCountProjection::getSpaceId,
                            ChatSpaceReaderCountProjection::getReaderCount)
                    .containsExactlyInAnyOrder(tuple(spaceId, 1L), tuple(second, 2L));
        }

        @Test
        @DisplayName("A deleted space and a space without readers have no row")
        void deletedAndUnreadSpaces_haveNoRow() {
            // Arrange: Ada is named on a deleted space that also has the Everyone group; the space has no readers.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID deletedSpace = insertSpace(organizationId, 1, true);
            insertSpaceMember(deletedSpace, ada);
            insertSpaceGroupLink(deletedSpace, insertGroup(organizationId, "EVERYONE", false));

            // Act: count the readers of both spaces.
            List<ChatSpaceReaderCountProjection> counts = chatSpaceMemberRepository.countReadersBySpaces(
                    List.of(spaceId, deletedSpace));

            // Assert: no row comes back.
            assertThat(counts).isEmpty();
        }
    }

    @Nested
    @DisplayName("insertMembersIfAbsent: naming users on a space in one statement")
    class InsertMembersIfAbsent {

        @Test
        @DisplayName("Users not named yet are named and counted")
        void newUsers_areNamed() {
            // Arrange: Ada and Alan are active members, neither named on the space.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID alan = insertMember(insertUser("alan"), "ACTIVE");

            // Act: name both on the space.
            int inserted = inTransaction(() -> chatSpaceMemberRepository.insertMembersIfAbsent(spaceId,
                    List.of(ada, alan)));

            // Assert: both are named, and both count as newly named.
            assertThat(inserted).isEqualTo(2);
            assertThat(countSpaceMembers(spaceId, ada)).isEqualTo(1);
            assertThat(countSpaceMembers(spaceId, alan)).isEqualTo(1);
        }

        @Test
        @DisplayName("A user named already stays named once and is not counted again")
        void namedUser_staysOnce() {
            // Arrange: Ada is named on the space already, Alan is not.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID alan = insertMember(insertUser("alan"), "ACTIVE");
            insertSpaceMember(spaceId, ada);

            // Act: name both on the space.
            int inserted = inTransaction(() -> chatSpaceMemberRepository.insertMembersIfAbsent(spaceId,
                    List.of(ada, alan)));

            // Assert: only Alan counts as newly named, and Ada still has one row.
            assertThat(inserted).isEqualTo(1);
            assertThat(countSpaceMembers(spaceId, ada)).isEqualTo(1);
            assertThat(countSpaceMembers(spaceId, alan)).isEqualTo(1);
        }

        @Test
        @DisplayName("An ID that is no user is not named")
        void unknownUser_isSkipped() {
            // Arrange: an ID no user has.
            UUID unknown = UUID.randomUUID();

            // Act: name it on the space.
            int inserted = inTransaction(() -> chatSpaceMemberRepository.insertMembersIfAbsent(spaceId,
                    List.of(unknown)));

            // Assert: nothing is named.
            assertThat(inserted).isZero();
            assertThat(countSpaceMembers(spaceId, unknown)).isZero();
        }
    }

    @Nested
    @DisplayName("deleteBySpaceIdAndUserId: taking a user off a space's list")
    class DeleteBySpaceIdAndUserId {

        @Test
        @DisplayName("A named user is taken off and the others stay")
        void namedUser_isTakenOff() {
            // Arrange: Ada and Alan are both named on the space.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID alan = insertMember(insertUser("alan"), "ACTIVE");
            insertSpaceMember(spaceId, ada);
            insertSpaceMember(spaceId, alan);

            // Act: take Ada off the space.
            int removed = inTransaction(() -> chatSpaceMemberRepository.deleteBySpaceIdAndUserId(spaceId, ada));

            // Assert: Ada's row is gone, Alan's stays.
            assertThat(removed).isEqualTo(1);
            assertThat(countSpaceMembers(spaceId, ada)).isZero();
            assertThat(countSpaceMembers(spaceId, alan)).isEqualTo(1);
        }

        @Test
        @DisplayName("A user who is not named removes nothing")
        void unnamedUser_removesNothing() {
            // Arrange: Ada is an active member, not named on the space.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");

            // Act: take Ada off the space.
            int removed = inTransaction(() -> chatSpaceMemberRepository.deleteBySpaceIdAndUserId(spaceId, ada));

            // Assert: no row is removed.
            assertThat(removed).isZero();
        }

        @Test
        @DisplayName("A user named on another space stays named there")
        void otherSpace_staysNamed() {
            // Arrange: Ada is named on the space and on a second space of the organization.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID otherSpace = insertSpace(organizationId, 1, false);
            insertSpaceMember(spaceId, ada);
            insertSpaceMember(otherSpace, ada);

            // Act: take Ada off the first space.
            int removed = inTransaction(() -> chatSpaceMemberRepository.deleteBySpaceIdAndUserId(spaceId, ada));

            // Assert: she is still named on the second space.
            assertThat(removed).isEqualTo(1);
            assertThat(countSpaceMembers(otherSpace, ada)).isEqualTo(1);
        }

        @Test
        @DisplayName("A user taken off the list still reads the space through its organization group")
        void groupMember_keepsReading() {
            // Arrange: Ada is named on the space and a live member of its custom group.
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceMember(spaceId, ada);
            insertSpaceGroupLink(spaceId, aCustomGroupWith(ada, false));

            // Act: take Ada off the space's list.
            int removed = inTransaction(() -> chatSpaceMemberRepository.deleteBySpaceIdAndUserId(spaceId, ada));

            // Assert: her row is gone, and she still reads the space.
            assertThat(removed).isEqualTo(1);
            assertThat(chatSpaceMemberRepository.existsReader(spaceId, ada)).isTrue();
        }
    }

    /**
     * Runs a modifying repository call in its own transaction, as the services do.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param action the repository call
     * @return what the call returns
     */
    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    private int countSpaceMembers(UUID space, UUID userId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM kazan.chat_space_members WHERE space_id = ? AND user_id = ?",
                Integer.class, space, userId);
    }

    /** A live custom group of the organization with this user as a member, live or removed. */
    private UUID aCustomGroupWith(UUID userId, boolean memberRemoved) {
        UUID groupId = insertGroup(organizationId, "CUSTOM", false);
        insertGroupMember(groupId, userId, memberRemoved);
        return groupId;
    }

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                id, "itest " + id);
        organizationIds.add(id);
        return id;
    }

    private UUID insertUser(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, last_name, status)
                VALUES (?, ?, ?, 'itest', 'ACTIVE'::shrine_identity_user_status_enum)
                """, id, name + "-" + id + "@itest.example", name);
        userIds.add(id);
        return id;
    }

    private UUID insertAgent() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, status, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id)
                VALUES (?, ?, ?, 'ACTIVE'::shrine_identity_user_status_enum, 'AGENT'::shrine_identity_user_kind_enum,
                        'CYBERSECURITY_ENGINEER'::shrine_identity_agent_role_enum,
                        'ROUTINE'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?)
                """, id, id + "@example.test", "agent " + id, organizationId);
        userIds.add(id);
        return id;
    }

    private UUID insertMember(UUID userId, String status) {
        jdbc.update("""
                INSERT INTO shrine.organization_members (id, organization_id, user_id, status, deleted)
                VALUES (?, ?, ?, CAST(? AS shrine_organization_member_status_enum), false)
                """, UUID.randomUUID(), organizationId, userId, status);
        return userId;
    }

    private UUID insertSpace(UUID organization, int position, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_spaces (id, name, position, organization_id, deleted)
                VALUES (?, ?, ?, ?, ?)
                """, id, "space " + id, position, organization, deleted);
        return id;
    }

    private void insertSpaceMember(UUID space, UUID userId) {
        jdbc.update("INSERT INTO kazan.chat_space_members (id, space_id, user_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), space, userId);
    }

    private UUID insertGroup(UUID organization, String type, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.organization_groups (id, organization_id, name, type, deleted)
                VALUES (?, ?, ?, CAST(? AS shrine_organization_group_type_enum), ?)
                """, id, organization, "group " + id, type, deleted);
        return id;
    }

    private void insertGroupMember(UUID groupId, UUID userId, boolean deleted) {
        jdbc.update("""
                INSERT INTO shrine.organization_group_members (id, group_id, user_id, deleted)
                VALUES (?, ?, ?, ?)
                """, UUID.randomUUID(), groupId, userId, deleted);
    }

    private void insertSpaceGroupLink(UUID space, UUID groupId) {
        jdbc.update("INSERT INTO kazan.chat_space_organization_groups (id, space_id, group_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), space, groupId);
    }
}
