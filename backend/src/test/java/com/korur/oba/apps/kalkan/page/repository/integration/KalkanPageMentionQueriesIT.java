package com.korur.oba.apps.kalkan.page.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.service.KalkanPageQueryService;
import com.korur.oba.apps.kalkan.permission.service.KalkanPermissionQueryService;
import com.korur.oba.apps.kalkan.support.AbstractKalkanIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * Proves against the real schema the three reads the mention provider relies on: pages by id, pages by
 * title and the readers of a root page.
 *
 * Bigger picture:
 * A mention must never show or notify across organizations, so each read is checked with a second
 * organization and with every soft-deleted or inactive row that has to stay out.
 */
class KalkanPageMentionQueriesIT extends AbstractKalkanIT {

    private static final int AMOUNT = 20;

    @Autowired
    private KalkanPageQueryService kalkanPageQueryService;

    @Autowired
    private KalkanPermissionQueryService kalkanPermissionQueryService;

    private Organization otherOrganization;
    private User otherOwner;

    @BeforeEach
    void setUpOtherOrganization() {
        otherOrganization = createOrganization(OrganizationStatus.ACTIVE);
        grantEveryAppToEveryone(otherOrganization);
        otherOwner = newMember(otherOrganization, OrganizationMemberRole.OWNER);
    }

    /** Creates a root page of the organization with an English title and, when given, a Turkish one. */
    private UUID createTitledPage(User caller, UUID organizationId, String englishTitle, String turkishTitle)
            throws Exception {
        String translations = translation("EN", englishTitle, "Body");
        if (turkishTitle != null) {
            translations = translations + "," + translation("TR", turkishTitle, "Govde");
        }
        String body = "{\"parentId\":null,\"slug\":\"p" + uniqueSuffix() + "\",\"compliance\":false,\"translations\":["
                + translations + "]}";
        String response = send(post(PAGES), caller, organizationId, body)
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(response, "$.data.id");
        return UUID.fromString(id);
    }

    private UUID createTitledPage(String englishTitle) throws Exception {
        return createTitledPage(owner, organization.getId(), englishTitle, null);
    }

    private void grantView(User caller, UUID organizationId, UUID pageId, User... grantees) throws Exception {
        List<String> grants = new ArrayList<>();
        for (User grantee : grantees) {
            grants.add("{\"userId\":\"" + grantee.getId() + "\",\"level\":\"VIEW\"}");
        }
        send(put(PAGES + "/{id}/permissions", pageId.toString()), caller, organizationId,
                "[" + String.join(",", grants) + "]").andExpect(status().isOk());
    }

    private void softDeletePage(UUID pageId) {
        jdbcTemplate.update("UPDATE kalkan.pages SET deleted = TRUE WHERE id = ?::uuid", pageId);
    }

    private Set<UUID> pageIdsOf(List<KalkanPage> pages) {
        Set<UUID> ids = new HashSet<>();
        for (KalkanPage page : pages) {
            ids.add(page.getId());
        }
        return ids;
    }

    private User newActiveMember() {
        return newMember(organization, OrganizationMemberRole.MEMBER);
    }

    @Nested
    @DisplayName("Reading pages by id")
    class GetEntities {

        @Test
        @DisplayName("A live page of the organization is returned and a page of another organization is not")
        void pageOfAnotherOrganization_isSkipped() throws Exception {
            // Arrange
            UUID ownPageId = createTitledPage("Own page");
            UUID foreignPageId = createTitledPage(otherOwner, otherOrganization.getId(), "Foreign page", null);

            // Act
            List<KalkanPage> pages = kalkanPageQueryService.getEntities(organization.getId(),
                    List.of(ownPageId, foreignPageId));

            // Assert
            assertEquals(Set.of(ownPageId), pageIdsOf(pages));
        }

        @Test
        @DisplayName("A deleted page is not returned")
        void deletedPage_isSkipped() throws Exception {
            // Arrange
            UUID livePageId = createTitledPage("Live page");
            UUID deletedPageId = createTitledPage("Deleted page");
            softDeletePage(deletedPageId);

            // Act
            List<KalkanPage> pages = kalkanPageQueryService.getEntities(organization.getId(),
                    List.of(livePageId, deletedPageId));

            // Assert
            assertEquals(Set.of(livePageId), pageIdsOf(pages));
        }
    }

    @Nested
    @DisplayName("Searching pages by title")
    class SearchByTitle {

        @Test
        @DisplayName("A title in either locale finds the page, whatever the case of the text")
        void translationInEitherLocale_findsThePage() throws Exception {
            // Arrange
            UUID pageId = createTitledPage(owner, organization.getId(), "Alpha handbook", "Birinci rehber");

            // Act
            List<KalkanPage> foundByEnglish = kalkanPageQueryService.searchByTitle(organization.getId(), "HANDBOOK",
                    AMOUNT);
            List<KalkanPage> foundByTurkish = kalkanPageQueryService.searchByTitle(organization.getId(), " rehber ",
                    AMOUNT);

            // Assert
            assertEquals(Set.of(pageId), pageIdsOf(foundByEnglish));
            assertEquals(Set.of(pageId), pageIdsOf(foundByTurkish));
        }

        @Test
        @DisplayName("A deleted page is not found")
        void deletedPage_isSkipped() throws Exception {
            // Arrange
            UUID livePageId = createTitledPage("Needle live");
            UUID deletedPageId = createTitledPage("Needle deleted");
            softDeletePage(deletedPageId);

            // Act
            List<KalkanPage> pages = kalkanPageQueryService.searchByTitle(organization.getId(), "needle", AMOUNT);

            // Assert
            assertEquals(Set.of(livePageId), pageIdsOf(pages));
        }

        @Test
        @DisplayName("A deleted translation is not matched")
        void deletedTranslation_isSkipped() throws Exception {
            // Arrange
            UUID pageId = createTitledPage(owner, organization.getId(), "Plain title", "Zebra baslik");
            jdbcTemplate.update("UPDATE kalkan.page_translations SET deleted = TRUE WHERE page_id = ?::uuid "
                    + "AND locale = 'TR'::page_page_translation_locale_enum", pageId);

            // Act
            List<KalkanPage> foundByDeletedTitle = kalkanPageQueryService.searchByTitle(organization.getId(), "zebra",
                    AMOUNT);
            List<KalkanPage> foundByLiveTitle = kalkanPageQueryService.searchByTitle(organization.getId(), "plain",
                    AMOUNT);

            // Assert
            assertTrue(foundByDeletedTitle.isEmpty());
            assertEquals(Set.of(pageId), pageIdsOf(foundByLiveTitle));
        }

        @Test
        @DisplayName("A page of another organization with the same title is not found")
        void pageOfAnotherOrganizationWithTheSameTitle_isSkipped() throws Exception {
            // Arrange
            UUID ownPageId = createTitledPage("Shared title");
            createTitledPage(otherOwner, otherOrganization.getId(), "Shared title", null);

            // Act
            List<KalkanPage> pages = kalkanPageQueryService.searchByTitle(organization.getId(), "shared title", AMOUNT);

            // Assert
            assertEquals(Set.of(ownPageId), pageIdsOf(pages));
        }

        @Test
        @DisplayName("A percent sign in the text matches itself, not any text")
        void percentSign_matchesLiterally() throws Exception {
            // Arrange
            UUID percentPageId = createTitledPage("Growth 100% plan");
            createTitledPage("Growth 100x plan");

            // Act
            List<KalkanPage> pages = kalkanPageQueryService.searchByTitle(organization.getId(), "100%", AMOUNT);

            // Assert
            assertEquals(Set.of(percentPageId), pageIdsOf(pages));
        }

        @Test
        @DisplayName("An underscore in the text matches itself, not any one character")
        void underscore_matchesLiterally() throws Exception {
            // Arrange
            UUID underscorePageId = createTitledPage("Code a_b here");
            createTitledPage("Code aXb here");

            // Act
            List<KalkanPage> pages = kalkanPageQueryService.searchByTitle(organization.getId(), "a_b", AMOUNT);

            // Assert
            assertEquals(Set.of(underscorePageId), pageIdsOf(pages));
        }
    }

    @Nested
    @DisplayName("Finding the active grantees of a root page")
    class FindActiveGrantees {

        private UUID rootId;

        @BeforeEach
        void setUpRoot() throws Exception {
            rootId = createTitledPage("Handbook root");
        }

        private Set<UUID> findGrantees(User... candidates) {
            List<UUID> candidateIds = new ArrayList<>();
            for (User candidate : candidates) {
                candidateIds.add(candidate.getId());
            }
            return kalkanPermissionQueryService.findActiveGrantees(organization.getId(), rootId, candidateIds);
        }

        @Test
        @DisplayName("A granted active member is returned")
        void grantedActiveMember_isReturned() throws Exception {
            // Arrange
            User grantee = newActiveMember();
            grantView(owner, organization.getId(), rootId, grantee);

            // Act
            Set<UUID> grantees = findGrantees(grantee);

            // Assert
            assertEquals(Set.of(grantee.getId()), grantees);
        }

        @Test
        @DisplayName("A grantee whose grant was revoked is not returned")
        void revokedGrant_isExcluded() throws Exception {
            // Arrange
            User revoked = newActiveMember();
            User kept = newActiveMember();
            grantView(owner, organization.getId(), rootId, revoked, kept);
            grantView(owner, organization.getId(), rootId, kept);

            // Act
            Set<UUID> grantees = findGrantees(revoked, kept);

            // Assert
            assertEquals(Set.of(kept.getId()), grantees);
        }

        @Test
        @DisplayName("A grantee whose membership is DISABLED is not returned")
        void disabledMembership_isExcluded() throws Exception {
            // Arrange
            User disabled = newActiveMember();
            grantView(owner, organization.getId(), rootId, disabled);
            jdbcTemplate.update("UPDATE shrine.organization_members SET status = 'DISABLED' WHERE user_id = ?::uuid "
                    + "AND organization_id = ?::uuid", disabled.getId(), organization.getId());

            // Act
            Set<UUID> grantees = findGrantees(disabled);

            // Assert
            assertTrue(grantees.isEmpty());
        }

        @Test
        @DisplayName("A grantee whose membership was removed is not returned")
        void removedMembership_isExcluded() throws Exception {
            // Arrange
            User removed = newActiveMember();
            grantView(owner, organization.getId(), rootId, removed);
            jdbcTemplate.update("UPDATE shrine.organization_members SET deleted = TRUE WHERE user_id = ?::uuid "
                    + "AND organization_id = ?::uuid", removed.getId(), organization.getId());

            // Act
            Set<UUID> grantees = findGrantees(removed);

            // Assert
            assertTrue(grantees.isEmpty());
        }

        @Test
        @DisplayName("A grantee whose user account is not ACTIVE is not returned")
        void nonActiveUser_isExcluded() throws Exception {
            // Arrange
            User suspended = newActiveMember();
            grantView(owner, organization.getId(), rootId, suspended);
            jdbcTemplate.update("UPDATE shrine.users SET status = 'DISABLED' WHERE id = ?::uuid", suspended.getId());

            // Act
            Set<UUID> grantees = findGrantees(suspended);

            // Assert
            assertTrue(grantees.isEmpty());
        }

        @Test
        @DisplayName("A candidate without a grant is not returned")
        void candidateWithoutGrant_isExcluded() throws Exception {
            // Arrange
            User granted = newActiveMember();
            User withoutGrant = newActiveMember();
            grantView(owner, organization.getId(), rootId, granted);

            // Act
            Set<UUID> grantees = findGrantees(granted, withoutGrant);

            // Assert
            assertEquals(Set.of(granted.getId()), grantees);
        }

        @Test
        @DisplayName("A granted member without Kalkan app access is not returned and a granted owner is")
        void grantedMemberWithoutKalkanAccess_isExcluded() throws Exception {
            // Arrange
            User grantedMember = newActiveMember();
            grantView(owner, organization.getId(), rootId, grantedMember, owner);
            jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE WHERE organization_id = ? "
                    + "AND app = 'KALKAN'::shrine_app_grant_app_enum", organization.getId());

            // Act
            Set<UUID> grantees = findGrantees(grantedMember, owner);

            // Assert
            assertEquals(Set.of(owner.getId()), grantees);
        }

        @Test
        @DisplayName("A root of another organization returns nobody, even for a user granted there")
        void rootOfAnotherOrganization_returnsNobody() throws Exception {
            // Arrange
            User foreignGrantee = newMember(otherOrganization, OrganizationMemberRole.MEMBER);
            UUID foreignRootId = createTitledPage(otherOwner, otherOrganization.getId(), "Foreign root", null);
            createMember(organization, foreignGrantee, OrganizationMemberRole.MEMBER,
                    OrganizationMemberStatus.ACTIVE);
            grantView(otherOwner, otherOrganization.getId(), foreignRootId, foreignGrantee);

            // Act
            Set<UUID> grantees = kalkanPermissionQueryService.findActiveGrantees(organization.getId(), foreignRootId,
                    List.of(foreignGrantee.getId()));

            // Assert
            assertTrue(grantees.isEmpty());
        }
    }
}
