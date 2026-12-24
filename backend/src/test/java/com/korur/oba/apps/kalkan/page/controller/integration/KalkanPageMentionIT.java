package com.korur.oba.apps.kalkan.page.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;
import org.awaitility.Awaitility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;

// 3. Java SDK
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.support.AbstractKalkanIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

import static com.korur.oba.shrine.mention.mock_data.MentionMocks.entityToken;
import static com.korur.oba.shrine.mention.mock_data.MentionMocks.userToken;

/**
 * Purpose:
 * Saves pages through their endpoints and reads the mentions that each save stored, against the migrated
 * PostgreSQL schema with the real grants, providers and inbox.
 *
 * Bigger picture:
 * Only the real stack shows that a page and its mentions are committed together, that storing them does not bump
 * the page version a second time, and that a page title reaches only people who may read the page. The rows are
 * read with plain SQL, so a test sees what was written. Each test has its own organization, so a database shared
 * with other tests is not disturbed.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Storing the mentions of a saved page")
class KalkanPageMentionIT extends AbstractKalkanIT {

    private static final String BY_PATH = PAGES + "/by-path";
    private static final String MENTIONED_IN = "/mentions/mentioned-in";
    private static final String SOURCE_IDS = "$.data[*].source.id";
    private static final String OUTCOME = "$.data.outcome";
    private static final String ENGLISH_TITLE = "Handbook";
    private static final String TURKISH_TITLE = "El kitabi";

    // One stored row, every column a save can set or must leave alone.
    private record StoredMention(UUID id, MentionEntityType targetType, UUID targetId, String label, int position,
                                 boolean viaBroadcast, UUID createdById, Instant createdAt, Instant updatedAt) {
    }

    // One inbox notification as its recipient gets it.
    private record InboxRow(UUID recipientId, UUID actorId, String app, String kind, String subject, String path) {
    }

    // The version of a page and the version its last push wrote; the second is null for a page never pushed.
    private record PageVersions(long version, Long pushedVersion) {
    }

    @Nested
    @DisplayName("Creating a page")
    class CreatePage {

        @Test
        @DisplayName("A new page stores the user and the page that its text names")
        void newPage_storesTheMentionsOfItsText() throws Exception {
            // Arrange: the admin has a page to refer to.
            UUID policy = aRoot("policy", english("No mention"));

            // Act: the admin creates a page that names the member and the other page.
            UUID handbook = aRoot("handbook", english("Ask " + userToken(member.getId()) + " about "
                    + entityToken(MentionEntityType.KALKAN_PAGE, policy)));

            // Assert: both are stored as mentioned by the admin, the page with its title.
            assertThat(storedMentions(handbook))
                    .extracting(StoredMention::targetType, StoredMention::targetId, StoredMention::createdById)
                    .containsExactly(tuple(MentionEntityType.KALKAN_PAGE, policy, admin.getId()),
                            tuple(MentionEntityType.USER, member.getId(), admin.getId()));
            assertThat(storedMentions(handbook).getFirst().label()).isEqualTo(ENGLISH_TITLE);
        }

        @Test
        @DisplayName("A code block left open in the Turkish text does not hide the mention in the English text")
        void openTurkishCodeBlock_doesNotHideTheEnglishMention() throws Exception {
            // Arrange: the Turkish text opens a code block, names the guest inside it and never closes it.
            String openCodeBlock = turkish("```\\n" + userToken(guest.getId()));

            // Act: the admin creates the page with an English text that names the member.
            UUID handbook = aRoot("handbook", openCodeBlock, english("Ask " + userToken(member.getId())));

            // Assert: the member is stored; the guest is part of the code example and is not.
            assertThat(storedMentions(handbook)).extracting(StoredMention::targetId).containsExactly(member.getId());
        }

        @Test
        @DisplayName("Everyone named in a page is stored, and only the member who may read it is told")
        void severalNamedUsers_onlyTheReaderIsTold() throws Exception {
            // Arrange: the member may read the admin's root page, and the guest may not.
            UUID handbook = aRoot("handbook", english("No mention"));
            grantViewBesideTheCreator(handbook, member);

            // Act: the admin creates a page below it that names the member, the guest and the admin.
            UUID onboarding = aPageBelow(handbook, "onboarding", english(userToken(member.getId()) + " "
                    + userToken(guest.getId()) + " " + userToken(admin.getId())));

            // Assert
            // All three are stored, in the order of the text.
            assertThat(storedMentions(onboarding)).extracting(StoredMention::targetId)
                    .containsExactly(member.getId(), guest.getId(), admin.getId());
            // The member is told, with the title and the address of the page.
            InboxRow memberNotice = new InboxRow(member.getId(), admin.getId(), "KALKAN", "MENTIONED",
                    ENGLISH_TITLE, "/pages/" + onboarding);
            Awaitility.await().atMost(Duration.ofSeconds(10))
                    .untilAsserted(() -> assertThat(inboxRows()).containsExactly(memberNotice));
            // For two seconds, that notification stays the only one of the organization.
            Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5))
                    .untilAsserted(() -> assertThat(inboxRows()).containsExactly(memberNotice));
        }

        @Test
        @DisplayName("People and pages of another organization and a page the author cannot read are not stored")
        void unreadableTargets_areNotStored() throws Exception {
            // Arrange
            // The admin owns a second organization, with a person and a page that the admin can read there.
            Organization otherOrganization = createOrganization();
            grantEveryAppToEveryone(otherOrganization);
            createMember(otherOrganization, admin, OrganizationMemberRole.OWNER, OrganizationMemberStatus.ACTIVE);
            User foreigner = newMember(otherOrganization, OrganizationMemberRole.MEMBER);
            UUID foreignPage = idOf(send(post(PAGES), admin, otherOrganization.getId(), createBody(null, "foreign"))
                    .andExpect(status().isCreated()));
            // The owner has a page in this organization on which the admin holds no grant.
            UUID hiddenPage = idOf(createPage(owner, null, "hidden").andExpect(status().isCreated()));

            // Act: the admin names all of them, and a member of this organization.
            UUID handbook = aRoot("handbook", english(userToken(foreigner.getId()) + " "
                    + entityToken(MentionEntityType.KALKAN_PAGE, foreignPage) + " "
                    + entityToken(MentionEntityType.KALKAN_PAGE, hiddenPage) + " " + userToken(member.getId())));

            // Assert: only the member of this organization has a row.
            assertThat(storedMentions(handbook)).extracting(StoredMention::targetId).containsExactly(member.getId());
        }
    }

    @Nested
    @DisplayName("Updating a page")
    class UpdatePage {

        @Test
        @DisplayName("A changed text stores whom and what it names now, and drops whom it no longer names")
        void changedText_replacesTheMentions() throws Exception {
            // Arrange: a page names the guest, and there is a page to refer to.
            UUID policy = aRoot("policy", english("No mention"));
            UUID handbook = aRoot("handbook", english("Ask " + userToken(guest.getId())));
            List<StoredMention> before = storedMentions(handbook);

            // Act: the new text names the member and the other page instead.
            update(handbook, 0, english("Ask " + userToken(member.getId()) + " about "
                    + entityToken(MentionEntityType.KALKAN_PAGE, policy))).andExpect(status().isOk());

            // Assert
            // The guest was stored by the first save.
            assertThat(before).extracting(StoredMention::targetId).containsExactly(guest.getId());
            // Now the other page and the member are stored, and the guest is gone.
            assertThat(storedMentions(handbook)).extracting(StoredMention::targetType, StoredMention::targetId)
                    .containsExactly(tuple(MentionEntityType.KALKAN_PAGE, policy),
                            tuple(MentionEntityType.USER, member.getId()));
        }

        @Test
        @DisplayName("A mention that is only in the Turkish text keeps its row when only the English text is saved")
        void turkishMention_survivesASaveOfEnglish() throws Exception {
            // Arrange: only the Turkish text names somebody, the member.
            UUID handbook = aRoot("handbook", turkish("Sor " + userToken(member.getId())), english("No mention"));
            List<StoredMention> before = storedMentions(handbook);

            // Act: the admin saves the English text alone, and it names the guest.
            update(handbook, 0, english("Ask " + userToken(guest.getId()))).andExpect(status().isOk());

            // Assert
            // The member was the only one stored.
            assertThat(before).extracting(StoredMention::targetId).containsExactly(member.getId());
            // The guest is added, so the save stored mentions, and the member still has the very same row.
            List<StoredMention> after = storedMentions(handbook);
            assertThat(after).extracting(StoredMention::targetId)
                    .containsExactlyInAnyOrder(member.getId(), guest.getId());
            assertThat(after).containsAll(before);
        }

        @Test
        @DisplayName("Taking the mention out of the Turkish text removes its row")
        void mentionTakenOutOfTurkish_isRemoved() throws Exception {
            // Arrange: only the Turkish text names somebody, the member.
            UUID handbook = aRoot("handbook", turkish("Sor " + userToken(member.getId())), english("No mention"));
            List<StoredMention> before = storedMentions(handbook);

            // Act: the admin saves the Turkish text without the member.
            update(handbook, 0, turkish("Kimse yok")).andExpect(status().isOk());

            // Assert: the member was stored and is not any more.
            assertThat(before).extracting(StoredMention::targetId).containsExactly(member.getId());
            assertThat(storedMentions(handbook)).isEmpty();
        }

        @Test
        @DisplayName("A save based on an outdated version is refused and leaves the mentions as they are")
        void outdatedVersion_leavesTheMentionsAsTheyAre() throws Exception {
            // Arrange: a page names the member, and an update has moved it on from its first version.
            UUID handbook = aRoot("handbook", english("Ask " + userToken(member.getId())));
            update(handbook, 0, english("Please ask " + userToken(member.getId()))).andExpect(status().isOk());
            List<StoredMention> before = storedMentions(handbook);

            // Act: a save that still starts from the first version names the guest.
            ResultActions answer = update(handbook, 0, english("Ask " + userToken(guest.getId())));

            // Assert: the save is refused, and the member's row is the same as before.
            answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("KLK_STA_002"));
            assertThat(before).extracting(StoredMention::targetId).containsExactly(member.getId());
            assertThat(storedMentions(handbook)).isEqualTo(before);
        }

        @Test
        @DisplayName("A save that stores a mention raises the page version by exactly one")
        void saveWithAMention_raisesTheVersionByOne() throws Exception {
            // Arrange: a page without a mention.
            UUID handbook = aRoot("handbook", english("No mention"));
            long versionBefore = storedVersions(handbook).version();

            // Act: the admin saves a text that names the member.
            ResultActions answer = update(handbook, versionBefore, english("Ask " + userToken(member.getId())));

            // Assert
            // The mention is stored.
            answer.andExpect(status().isOk());
            assertThat(storedMentions(handbook)).extracting(StoredMention::targetId).containsExactly(member.getId());
            // The stored version is one higher, and the editor is given that same version for the next save.
            assertThat(storedVersions(handbook).version()).isEqualTo(versionBefore + 1);
            assertThat(versionOf(answer)).isEqualTo(versionBefore + 1);
        }
    }

    @Nested
    @DisplayName("Pushing a page by its path")
    class UpsertByPath {

        @Test
        @DisplayName("A push stores the mentions of the page it creates, and of the page it updates")
        void createdAndUpdatedPage_storeTheMentionsOfTheText() throws Exception {
            // Arrange: there is a page to refer to.
            UUID policy = aRoot("policy", english("No mention"));

            // Act: the first push creates a page that names both, and the second push names the guest instead.
            ResultActions created = push("handbook", false, english("Ask " + userToken(member.getId()) + " about "
                    + entityToken(MentionEntityType.KALKAN_PAGE, policy)));
            UUID handbook = idOf(created);
            List<StoredMention> afterCreating = storedMentions(handbook);
            ResultActions updated = push("handbook", false, english("Ask " + userToken(guest.getId()) + " about "
                    + entityToken(MentionEntityType.KALKAN_PAGE, policy)));

            // Assert
            // The created page has the other page and the member.
            created.andExpect(status().isOk()).andExpect(jsonPath(OUTCOME).value("CREATED"));
            assertThat(afterCreating).extracting(StoredMention::targetType, StoredMention::targetId)
                    .containsExactly(tuple(MentionEntityType.KALKAN_PAGE, policy),
                            tuple(MentionEntityType.USER, member.getId()));
            // The updated page has the other page and the guest.
            updated.andExpect(status().isOk()).andExpect(jsonPath(OUTCOME).value("UPDATED"));
            assertThat(storedMentions(handbook)).extracting(StoredMention::targetType, StoredMention::targetId)
                    .containsExactly(tuple(MentionEntityType.KALKAN_PAGE, policy),
                            tuple(MentionEntityType.USER, guest.getId()));
        }

        @Test
        @DisplayName("A push with a mention marks the version it wrote, so the next push needs no force")
        void pushWithAMention_marksTheVersionItWrote() throws Exception {
            // Arrange: a push has created a page that names the member.
            UUID handbook = idOf(push("handbook", false, english("Ask " + userToken(member.getId()))));
            PageVersions afterCreating = storedVersions(handbook);

            // Act: a second push without force brings a new text that also names the guest.
            ResultActions secondPush = push("handbook", false,
                    english("Ask " + userToken(member.getId()) + " or " + userToken(guest.getId())));

            // Assert
            // The first push marked the version the page had after it.
            assertThat(afterCreating.pushedVersion()).isEqualTo(afterCreating.version());
            // The second push is accepted, raises the version by one and marks that version.
            secondPush.andExpect(status().isOk()).andExpect(jsonPath(OUTCOME).value("UPDATED"));
            PageVersions afterUpdating = storedVersions(handbook);
            assertThat(afterUpdating.version()).isEqualTo(afterCreating.version() + 1);
            assertThat(afterUpdating.pushedVersion()).isEqualTo(afterUpdating.version());
        }

        @Test
        @DisplayName("A dry run stores no mention, for a new page or for a changed one")
        void dryRun_changesNoMentions() throws Exception {
            // Arrange: a pushed page names the member.
            UUID handbook = idOf(push("handbook", false, english("Ask " + userToken(member.getId()))));
            List<StoredMention> before = storedMentions(handbook);

            // Act: dry runs of a new page below it and of a new text both name the guest.
            ResultActions newPage = push("handbook/onboarding", true, english("Ask " + userToken(guest.getId())));
            ResultActions changedPage = push("handbook", true, english("Ask " + userToken(guest.getId())));

            // Assert
            // Both answer what a real push would do.
            newPage.andExpect(status().isOk()).andExpect(jsonPath(OUTCOME).value("CREATED"));
            changedPage.andExpect(status().isOk()).andExpect(jsonPath(OUTCOME).value("UPDATED"));
            // The member's row is the same, and it is still the only one of the organization.
            assertThat(before).extracting(StoredMention::targetId).containsExactly(member.getId());
            assertThat(storedMentions(handbook)).isEqualTo(before);
            assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE organization_id = ?",
                    organization.getId())).isEqualTo(1);
        }

        @Test
        @DisplayName("An unchanged push keeps a mention that its sender can no longer read")
        void unchangedPush_changesNoMentions() throws Exception {
            // Arrange
            // The admin pushes a page that refers to another page of theirs.
            UUID policy = aRoot("policy", english("No mention"));
            String text = english("See " + entityToken(MentionEntityType.KALKAN_PAGE, policy));
            UUID handbook = idOf(push("handbook", false, text));
            List<StoredMention> before = storedMentions(handbook);
            // The owner takes that other page away from the admin, so storing the mentions again would drop it.
            send(put(PAGES + "/{id}/permissions", policy.toString()), owner, "[]").andExpect(status().isOk());

            // Act: the admin pushes the same text again.
            ResultActions answer = push("handbook", false, text);

            // Assert: nothing was written, and the row is the same as before.
            answer.andExpect(status().isOk()).andExpect(jsonPath(OUTCOME).value("UNCHANGED"));
            assertThat(before).extracting(StoredMention::targetId).containsExactly(policy);
            assertThat(storedMentions(handbook)).isEqualTo(before);
        }
    }

    @Nested
    @DisplayName("Deleting and restoring a page")
    class DeleteAndRestorePage {

        @Test
        @DisplayName("A deleted page and its subpage leave Mentioned in, and return with the same rows once restored")
        void deletedTree_isListedAgainOnceRestored() throws Exception {
            // Arrange: a page and its subpage both name the member.
            UUID handbook = aRoot("handbook", english("Ask " + userToken(member.getId())));
            UUID onboarding = aPageBelow(handbook, "onboarding", english("Ask " + userToken(member.getId())));
            List<StoredMention> handbookBefore = storedMentions(handbook);
            List<StoredMention> onboardingBefore = storedMentions(onboarding);

            // Act: the owner asks where the member is mentioned after the delete and again after the restore.
            deletePage(admin, handbook.toString()).andExpect(status().isOk());
            ResultActions whileDeleted = listWhereTheMemberIsMentioned();
            restorePage(admin, handbook.toString()).andExpect(status().isOk());
            ResultActions afterRestore = listWhereTheMemberIsMentioned();

            // Assert
            // While the page is deleted, neither page is listed.
            whileDeleted.andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
            // Restored, both are listed without a new save.
            afterRestore.andExpect(status().isOk()).andExpect(jsonPath(SOURCE_IDS,
                    containsInAnyOrder(handbook.toString(), onboarding.toString())));
            // Each page had one row and still has the very same one.
            assertThat(handbookBefore).hasSize(1);
            assertThat(storedMentions(handbook)).isEqualTo(handbookBefore);
            assertThat(onboardingBefore).hasSize(1);
            assertThat(storedMentions(onboarding)).isEqualTo(onboardingBefore);
        }
    }

    // A root page the admin creates with these translations; only the admin is granted on it.
    private UUID aRoot(String slug, String... translations) throws Exception {
        return create(null, slug, translations);
    }

    // A page the admin creates below another one; the grants of the root count for it.
    private UUID aPageBelow(UUID parent, String slug, String... translations) throws Exception {
        return create(parent.toString(), slug, translations);
    }

    private UUID create(String parentId, String slug, String... translations) throws Exception {
        return idOf(send(post(PAGES), admin, "{\"parentId\":" + quote(parentId) + ",\"slug\":\"" + slug
                + "\",\"compliance\":false,\"translations\":[" + String.join(",", translations) + "]}")
                .andExpect(status().isCreated()));
    }

    private static UUID idOf(ResultActions answer) throws Exception {
        String pageId = JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.data.id");
        return UUID.fromString(pageId);
    }

    // An English text; a line break in the body has to be written as in JSON.
    private static String english(String body) {
        return translation("EN", ENGLISH_TITLE, body);
    }

    // A Turkish text; a line break in the body has to be written as in JSON.
    private static String turkish(String body) {
        return translation("TR", TURKISH_TITLE, body);
    }

    // The admin saves these translations of a page, based on the given version.
    private ResultActions update(UUID page, long version, String... translations) throws Exception {
        return updatePage(admin, page.toString(), "{\"version\":" + version + ",\"translations\":["
                + String.join(",", translations) + "]}");
    }

    // The admin pushes these translations to a path without force.
    private ResultActions push(String path, boolean dryRun, String... translations) throws Exception {
        return send(put(BY_PATH).param("dryRun", String.valueOf(dryRun)), admin, "{\"path\":\"" + path
                + "\",\"force\":false,\"translations\":[" + String.join(",", translations) + "]}");
    }

    // The permission list is replaced as a whole, so the creator's MANAGE grant is kept in it.
    private void grantViewBesideTheCreator(UUID root, User reader) throws Exception {
        send(put(PAGES + "/{id}/permissions", root.toString()), owner,
                "[{\"userId\":\"" + admin.getId() + "\",\"level\":\"MANAGE\"},"
                        + "{\"userId\":\"" + reader.getId() + "\",\"level\":\"VIEW\"}]").andExpect(status().isOk());
    }

    // Asked by the owner, who reads every page and person of the organization.
    private ResultActions listWhereTheMemberIsMentioned() throws Exception {
        return send(get(MENTIONED_IN).param("type", MentionEntityType.USER.name())
                .param("id", member.getId().toString()), owner, null);
    }

    // The rows of a page, mentioned pages before users and each type by position.
    private List<StoredMention> storedMentions(UUID page) {
        return jdbcTemplate.query("SELECT m.* FROM shrine.entity_mentions m WHERE m.organization_id = ? "
                + "AND m.source_type = ? AND m.source_id = ? ORDER BY m.target_type, m.position",
                (ResultSet row, int rowNumber) -> new StoredMention(
                        row.getObject("id", UUID.class),
                        MentionEntityType.valueOf(row.getString("target_type")),
                        row.getObject("target_id", UUID.class),
                        row.getString("target_label"),
                        row.getInt("position"),
                        row.getBoolean("via_broadcast"),
                        row.getObject("created_by_id", UUID.class),
                        row.getTimestamp("created_at").toInstant(),
                        row.getTimestamp("updated_at").toInstant()),
                organization.getId(), MentionEntityType.KALKAN_PAGE.name(), page);
    }

    // Every inbox notification of the test organization, whoever got it.
    private List<InboxRow> inboxRows() {
        return jdbcTemplate.query("SELECT n.* FROM shrine.inbox_notifications n WHERE n.organization_id = ?",
                (ResultSet row, int rowNumber) -> new InboxRow(
                        row.getObject("recipient_id", UUID.class),
                        row.getObject("actor_id", UUID.class),
                        row.getString("app"),
                        row.getString("kind"),
                        row.getString("subject"),
                        row.getString("path")),
                organization.getId());
    }

    private PageVersions storedVersions(UUID page) {
        return jdbcTemplate.queryForObject("SELECT p.version, p.pushed_version FROM kalkan.pages p WHERE p.id = ?",
                (ResultSet row, int rowNumber) -> new PageVersions(row.getLong("version"),
                        row.getObject("pushed_version", Long.class)),
                page);
    }
}
