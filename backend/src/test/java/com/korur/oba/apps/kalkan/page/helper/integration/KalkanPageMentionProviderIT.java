package com.korur.oba.apps.kalkan.page.helper.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.page.helper.KalkanPageMentionProvider;
import com.korur.oba.apps.kalkan.support.AbstractKalkanIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Proves against the real schema who gets a Kalkan page as a mention target and who is told about a
 * mention of it.
 *
 * Bigger picture:
 * The rules live in queries over memberships, app grants and page grants. A case that takes access
 * away first shows that the user could read the page, so the refusal proves the rule.
 */
class KalkanPageMentionProviderIT extends AbstractKalkanIT {

    private static final int AMOUNT = 20;
    /** The title the request helpers give a page with the slug "handbook". */
    private static final String TITLE = "Title handbook";

    @Autowired
    private KalkanPageMentionProvider provider;

    @Autowired
    private MentionProviderRegistry mentionProviderRegistry;

    /** Grants VIEW on a root page to exactly these users, replacing every earlier grant. */
    private void grantView(UUID rootId, User... grantees) throws Exception {
        StringBuilder grants = new StringBuilder();
        // One grant per user, separated by commas.
        for (User grantee : grantees) {
            if (!grants.isEmpty()) {
                grants.append(',');
            }
            grants.append("{\"userId\":\"").append(grantee.getId()).append("\",\"level\":\"VIEW\"}");
        }
        send(put(PAGES + "/{id}/permissions", rootId.toString()), owner, "[" + grants + "]")
                .andExpect(status().isOk());
    }

    /** A new person with the role who reads the page: an owner by the role, anyone else by a grant. */
    private User aReaderOfThePage(OrganizationMemberRole role, UUID pageId) throws Exception {
        User reader = newMember(organization, role);
        // An owner needs no grant, so none is given and the role alone is under test.
        if (role != OrganizationMemberRole.OWNER) {
            grantView(pageId, reader);
        }
        return reader;
    }

    /** A root page created by the ADMIN, on which no OWNER holds a grant. */
    private UUID aPageOfTheAdmin() throws Exception {
        return UUID.fromString(createdId(admin, null, "handbook"));
    }

    private static MentionTargetSummary targetOf(UUID pageId, String label) {
        return new MentionTargetSummary(MentionEntityType.KALKAN_PAGE, pageId, label, "/pages/" + pageId);
    }

    /** All three reads of the test organization give the user the page. */
    private void assertCanRead(User user, UUID pageId, String title) {
        MentionTargetSummary target = targetOf(pageId, title);
        assertEquals(List.of(target), provider.search(user, organization.getId(), title, AMOUNT));
        assertEquals(Map.of(pageId, target), provider.resolveReadable(user, organization.getId(), List.of(pageId)));
        assertEquals(Set.of(user.getId()),
                provider.filterReaders(organization.getId(), pageId, List.of(user.getId())));
    }

    /** None of the three reads of the test organization gives the user the page. */
    private void assertCannotRead(User user, UUID pageId, String title) {
        assertTrue(provider.search(user, organization.getId(), title, AMOUNT).isEmpty());
        assertTrue(provider.resolveReadable(user, organization.getId(), List.of(pageId)).isEmpty());
        assertTrue(provider.filterReaders(organization.getId(), pageId, List.of(user.getId())).isEmpty());
    }

    @Nested
    @DisplayName("Who may read a mentioned page")
    class ReadingAPage {

        @Test
        @DisplayName("A page of another organization stays hidden, also from a user who owns both")
        void pageOfAnotherOrganization_isHiddenFromAnOwnerOfBoth() throws Exception {
            // Arrange
            // A second organization has its own owner and a page.
            Organization otherOrganization = createOrganization(OrganizationStatus.ACTIVE);
            grantEveryAppToEveryone(otherOrganization);
            User otherOwner = newMember(otherOrganization, OrganizationMemberRole.OWNER);
            String response = send(post(PAGES), otherOwner, otherOrganization.getId(), createBody(null, "handbook"))
                    .andReturn().getResponse().getContentAsString();
            UUID foreignPageId = UUID.fromString(JsonPath.read(response, "$.data.id"));
            // The owner of the test organization owns the second one too, and can read the page there.
            createMember(otherOrganization, owner, OrganizationMemberRole.OWNER, OrganizationMemberStatus.ACTIVE);
            assertEquals(Set.of(owner.getId()),
                    provider.filterReaders(otherOrganization.getId(), foreignPageId, List.of(owner.getId())));

            // Act and Assert: asked in the test organization, the page does not exist.
            assertCannotRead(owner, foreignPageId, TITLE);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = OrganizationMemberRole.class, names = {"MEMBER", "ADMIN"})
        @DisplayName("A member or admin without a grant on the page gets nothing")
        void noGrant_readsNothing(OrganizationMemberRole role) throws Exception {
            // Arrange
            // The owner creates the page, so only the owner is granted on it and can read it.
            UUID pageId = UUID.fromString(createdId(owner, null, "handbook"));
            assertCanRead(owner, pageId, TITLE);
            User withoutGrant = newMember(organization, role);

            // Act and Assert: the role alone opens nothing.
            assertCannotRead(withoutGrant, pageId, TITLE);
        }

        @Test
        @DisplayName("An owner reads a page without a grant")
        void ownerWithoutGrant_reads() throws Exception {
            // Arrange: the admin creates the page, so the owner holds no grant on it.
            UUID pageId = aPageOfTheAdmin();

            // Act and Assert: the owner reads it all the same.
            assertCanRead(owner, pageId, TITLE);
        }

        @Test
        @DisplayName("A guest granted on a root reads the root and the pages below it")
        void guestGrantedOnTheRoot_readsTheRootAndItsSubpage() throws Exception {
            // Arrange
            // A root page has a page below it; the guest cannot read it yet.
            UUID rootId = UUID.fromString(createdId(owner, null, "handbook"));
            UUID childId = UUID.fromString(createdId(owner, rootId.toString(), "chapter"));
            assertCannotRead(guest, childId, "Title chapter");
            // The guest is granted VIEW on the root only.
            grantView(rootId, guest);

            // Act and Assert: both pages are readable.
            assertCanRead(guest, rootId, TITLE);
            assertCanRead(guest, childId, "Title chapter");
        }
    }

    @Nested
    @DisplayName("Losing access to a mentioned page")
    class LosingAccess {

        @Test
        @DisplayName("A deleted page is gone for an owner and for a granted member")
        void deletedPage_isGone() throws Exception {
            // Arrange
            // An owner and a granted member can both read the page.
            UUID pageId = aPageOfTheAdmin();
            User grantee = aReaderOfThePage(OrganizationMemberRole.MEMBER, pageId);
            assertCanRead(owner, pageId, TITLE);
            assertCanRead(grantee, pageId, TITLE);
            // The owner deletes the page.
            deletePage(owner, pageId.toString()).andExpect(status().isOk());

            // Act and Assert: neither of them gets it any more.
            assertCannotRead(owner, pageId, TITLE);
            assertCannotRead(grantee, pageId, TITLE);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = OrganizationMemberRole.class, names = {"OWNER", "MEMBER"})
        @DisplayName("A disabled user account reads nothing")
        void disabledAccount_readsNothing(OrganizationMemberRole role) throws Exception {
            // Arrange
            // The person can read the page.
            UUID pageId = aPageOfTheAdmin();
            User reader = aReaderOfThePage(role, pageId);
            assertCanRead(reader, pageId, TITLE);
            // Their account is disabled, and the user is read again as a request would read it.
            jdbcTemplate.update("UPDATE shrine.users SET status = 'DISABLED' WHERE id = ?::uuid", reader.getId());
            User disabled = userRepository.findById(reader.getId()).orElseThrow();

            // Act and Assert: nothing is left.
            assertCannotRead(disabled, pageId, TITLE);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = OrganizationMemberRole.class, names = {"OWNER", "MEMBER"})
        @DisplayName("A removed membership reads nothing")
        void removedMembership_readsNothing(OrganizationMemberRole role) throws Exception {
            // Arrange
            // The person can read the page.
            UUID pageId = aPageOfTheAdmin();
            User reader = aReaderOfThePage(role, pageId);
            assertCanRead(reader, pageId, TITLE);
            // They are removed from the organization.
            jdbcTemplate.update("UPDATE shrine.organization_members SET deleted = TRUE WHERE user_id = ?::uuid "
                    + "AND organization_id = ?::uuid", reader.getId(), organization.getId());

            // Act and Assert: nothing is left.
            assertCannotRead(reader, pageId, TITLE);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = OrganizationMemberRole.class, names = {"OWNER", "MEMBER"})
        @DisplayName("A disabled membership reads nothing")
        void disabledMembership_readsNothing(OrganizationMemberRole role) throws Exception {
            // Arrange
            // The person can read the page.
            UUID pageId = aPageOfTheAdmin();
            User reader = aReaderOfThePage(role, pageId);
            assertCanRead(reader, pageId, TITLE);
            // Their membership is disabled.
            jdbcTemplate.update("UPDATE shrine.organization_members SET status = 'DISABLED' WHERE user_id = ?::uuid "
                    + "AND organization_id = ?::uuid", reader.getId(), organization.getId());

            // Act and Assert: nothing is left.
            assertCannotRead(reader, pageId, TITLE);
        }

        @Test
        @DisplayName("A page grant without the Kalkan app grant opens nothing")
        void kalkanAppGrantGone_readsNothing() throws Exception {
            // Arrange
            // A granted member can read the page.
            UUID pageId = aPageOfTheAdmin();
            User grantee = aReaderOfThePage(OrganizationMemberRole.MEMBER, pageId);
            assertCanRead(grantee, pageId, TITLE);
            // The organization takes Kalkan away, while the page grant stays.
            jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE WHERE organization_id = ? "
                    + "AND app = 'KALKAN'::shrine_app_grant_app_enum", organization.getId());

            // Act and Assert: nothing is left.
            assertCannotRead(grantee, pageId, TITLE);
        }

        @Test
        @DisplayName("A revoked page grant opens nothing")
        void revokedPageGrant_readsNothing() throws Exception {
            // Arrange
            // A granted member can read the page.
            UUID pageId = aPageOfTheAdmin();
            User grantee = aReaderOfThePage(OrganizationMemberRole.MEMBER, pageId);
            assertCanRead(grantee, pageId, TITLE);
            // Every grant on the page is replaced by an empty list.
            grantView(pageId);

            // Act and Assert: nothing is left.
            assertCannotRead(grantee, pageId, TITLE);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = OrganizationMemberRole.class, names = {"OWNER", "MEMBER"})
        @DisplayName("A disabled organization shows its pages to nobody")
        void disabledOrganization_readsNothing(OrganizationMemberRole role) throws Exception {
            // Arrange
            // The person can read the page.
            UUID pageId = aPageOfTheAdmin();
            User reader = aReaderOfThePage(role, pageId);
            assertCanRead(reader, pageId, TITLE);
            // The organization is disabled.
            jdbcTemplate.update("UPDATE shrine.organizations SET status = 'DISABLED' WHERE id = ?::uuid",
                    organization.getId());

            // Act and Assert: nothing is left.
            assertCannotRead(reader, pageId, TITLE);
        }
    }

    @Nested
    @DisplayName("Naming and serving a mentioned page")
    class NamingAPage {

        @Test
        @DisplayName("A page in two languages is labelled in Turkish, also when found by its English title")
        void bilingualPage_isLabelledInTurkish() throws Exception {
            // Arrange: a page with an English and a Turkish title.
            String body = "{\"parentId\":null,\"slug\":\"handbook\",\"compliance\":false,\"translations\":["
                    + translation("EN", "Security handbook", "Body") + ","
                    + translation("TR", "Guvenlik rehberi", "Govde") + "]}";
            String response = send(post(PAGES), owner, body).andReturn().getResponse().getContentAsString();
            UUID pageId = UUID.fromString(JsonPath.read(response, "$.data.id"));
            MentionTargetSummary turkishTarget = targetOf(pageId, "Guvenlik rehberi");

            // Act: the owner searches by each title and resolves the page.
            List<MentionTargetSummary> foundByTurkish = provider.search(owner, organization.getId(), "rehberi", AMOUNT);
            List<MentionTargetSummary> foundByEnglish =
                    provider.search(owner, organization.getId(), "handbook", AMOUNT);
            Map<UUID, MentionTargetSummary> resolved =
                    provider.resolveReadable(owner, organization.getId(), List.of(pageId));

            // Assert: every answer carries the Turkish title.
            assertEquals(List.of(turkishTarget), foundByTurkish);
            assertEquals(List.of(turkishTarget), foundByEnglish);
            assertEquals(Map.of(pageId, turkishTarget), resolved);
        }

        @Test
        @DisplayName("The application serves page mentions with this provider")
        void registry_findsThisProvider() {
            // Act and Assert: the registry of the running application answers with the provider.
            assertSame(provider, mentionProviderRegistry.findProvider(MentionEntityType.KALKAN_PAGE));
        }
    }
}
