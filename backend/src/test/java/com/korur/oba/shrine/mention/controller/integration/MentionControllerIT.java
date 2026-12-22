package com.korur.oba.shrine.mention.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.support.AbstractKalkanIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.repository.EntityMentionRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Purpose:
 * Runs both mention endpoints against the migrated PostgreSQL schema, with the access interceptor, the real app
 * grants and the real providers of users and Kalkan pages.
 *
 * Bigger picture:
 * Only the real stack shows that a caller learns nothing about an object they cannot read: a page without a grant,
 * a closed app and another organization all look like an object that does not exist.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Seeing where an object is mentioned and what a mention points to")
class MentionControllerIT extends AbstractKalkanIT {

    private static final String MENTIONED_IN = "/mentions/mentioned-in";
    private static final String RESOLVE = "/mentions/resolve";
    private static final String ERROR_CODE = "$.error.code";
    private static final String SOURCE_IDS = "$.data[*].source.id";
    private static final String TARGET_NOT_FOUND = "MEN_NOT_001";
    private static final String INVALID_FIELDS = "GEN_VAL_001";
    private static final String OLDEST = "2026-12-21T08:00:00Z";
    private static final String MIDDLE = "2026-12-21T09:00:00Z";
    private static final String NEWEST = "2026-12-21T10:00:00Z";

    @Autowired
    private EntityMentionRepository entityMentionRepository;

    @Nested
    @DisplayName("GET /mentions/mentioned-in")
    class ListMentionedIn {

        @Test
        @DisplayName("Every readable source is listed newest first, with its label, app, path and mention time")
        void severalSources_areListedNewestFirst() throws Exception {
            // Arrange: two pages and the admin mention the member, saved out of time order.
            UUID handbook = aPage(owner, "handbook");
            UUID policy = aPage(owner, "policy");
            saveMentionOfTheMember(MentionEntityType.USER, admin.getId(), MIDDLE);
            saveMentionOfTheMember(MentionEntityType.KALKAN_PAGE, handbook, NEWEST);
            saveMentionOfTheMember(MentionEntityType.KALKAN_PAGE, policy, OLDEST);

            // Act: the owner asks where the member is mentioned.
            ResultActions answer = listMentionedIn(owner, MentionEntityType.USER, member.getId());

            // Assert
            // The sources come newest first, each with the time of its own mention.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath(SOURCE_IDS,
                            contains(handbook.toString(), admin.getId().toString(), policy.toString())))
                    .andExpect(jsonPath("$.data[*].mentionedAt", contains(NEWEST, MIDDLE, OLDEST)));
            // A page shows its title and links into Kalkan.
            answer.andExpect(jsonPath("$.data[0].source.type").value("KALKAN_PAGE"))
                    .andExpect(jsonPath("$.data[0].source.label").value("Title handbook"))
                    .andExpect(jsonPath("$.data[0].source.app").value("KALKAN"))
                    .andExpect(jsonPath("$.data[0].source.path").value("/pages/" + handbook));
            // A user belongs to no app and links nowhere.
            answer.andExpect(jsonPath("$.data[1].source.type").value("USER"))
                    .andExpect(jsonPath("$.data[1].source.app").value(nullValue()))
                    .andExpect(jsonPath("$.data[1].source.path").value(""));
        }

        @Test
        @DisplayName("A guest sees only the source page they are granted on")
        void sourceWithoutAGrant_isLeftOut() throws Exception {
            // Arrange
            // Two pages mention the member.
            UUID granted = aPage(owner, "handbook");
            UUID hidden = aPage(owner, "policy");
            saveMentionOfTheMember(MentionEntityType.KALKAN_PAGE, granted, MIDDLE);
            saveMentionOfTheMember(MentionEntityType.KALKAN_PAGE, hidden, NEWEST);
            // The guest may read one of them.
            grantView(granted, guest);

            // Act: the guest asks where the member is mentioned.
            ResultActions answer = listMentionedIn(guest, MentionEntityType.USER, member.getId());

            // Assert: only the granted page is listed.
            answer.andExpect(status().isOk()).andExpect(jsonPath(SOURCE_IDS, contains(granted.toString())));
        }

        @Test
        @DisplayName("A deleted source page is left out and is listed again once restored")
        void deletedSource_isListedAgainOnceRestored() throws Exception {
            // Arrange: a page mentions the member; the mention is saved this once only.
            UUID handbook = aPage(owner, "handbook");
            saveMentionOfTheMember(MentionEntityType.KALKAN_PAGE, handbook, MIDDLE);

            // Act: the owner asks before the delete, after it, and after the restore.
            ResultActions before = listMentionedIn(owner, MentionEntityType.USER, member.getId());
            deletePage(owner, handbook.toString()).andExpect(status().isOk());
            ResultActions whileDeleted = listMentionedIn(owner, MentionEntityType.USER, member.getId());
            restorePage(owner, handbook.toString()).andExpect(status().isOk());
            ResultActions afterRestore = listMentionedIn(owner, MentionEntityType.USER, member.getId());

            // Assert
            // The page is listed at first.
            before.andExpect(status().isOk())
                    .andExpect(jsonPath(SOURCE_IDS, contains(handbook.toString())))
                    .andExpect(jsonPath("$.data[0].mentionedAt").value(MIDDLE));
            // While it is deleted the list is empty.
            whileDeleted.andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
            // Restored, it is listed with the time of the same mention.
            afterRestore.andExpect(status().isOk())
                    .andExpect(jsonPath(SOURCE_IDS, contains(handbook.toString())))
                    .andExpect(jsonPath("$.data[0].mentionedAt").value(MIDDLE));
        }

        @Test
        @DisplayName("A mention recorded in another organization is not listed")
        void mentionOfAnotherOrganization_isLeftOut() throws Exception {
            // Arrange: another organization records that the admin, who is readable here, mentions the member.
            Organization otherOrganization = createOrganization();
            saveMention(otherOrganization, MentionEntityType.USER, admin.getId(), member.getId(), MIDDLE);

            // Act: the owner asks where the member is mentioned.
            ResultActions answer = listMentionedIn(owner, MentionEntityType.USER, member.getId());

            // Assert: nothing is listed, although both people can be read here.
            answer.andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        @DisplayName("A page that does not exist is not found")
        void unknownTarget_isNotFound() throws Exception {
            // Arrange: an id no page has.
            UUID unknown = UUID.randomUUID();

            // Act: the owner asks where it is mentioned.
            ResultActions answer = listMentionedIn(owner, MentionEntityType.KALKAN_PAGE, unknown);

            // Assert
            assertTargetNotFound(answer);
        }

        @Test
        @DisplayName("A page of another organization is not found, also for an owner of both")
        void targetOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange: the owner also owns a second organization, which has a page.
            Organization otherOrganization = aSecondOrganizationOfTheOwner();
            UUID foreignPage = aPageOf(otherOrganization);

            // Act: the owner asks about that page from the first organization.
            ResultActions answer = listMentionedIn(owner, MentionEntityType.KALKAN_PAGE, foreignPage);

            // Assert
            assertTargetNotFound(answer);
        }

        @Test
        @DisplayName("A page the member has no grant on is not found")
        void targetWithoutAGrant_isNotFound() throws Exception {
            // Arrange: the owner creates a page and grants it to nobody.
            UUID ungranted = aPage(owner, "handbook");

            // Act: the member asks where it is mentioned.
            ResultActions answer = listMentionedIn(member, MentionEntityType.KALKAN_PAGE, ungranted);

            // Assert
            assertTargetNotFound(answer);
        }

        @Test
        @DisplayName("A granted page is not found once Kalkan is closed to the member")
        void targetOfAClosedApp_isNotFound() throws Exception {
            // Arrange: the member may read a page.
            UUID handbook = aPage(owner, "handbook");
            grantView(handbook, member);

            // Act: the member asks before and after the organization takes Kalkan away.
            ResultActions whileOpen = listMentionedIn(member, MentionEntityType.KALKAN_PAGE, handbook);
            closeKalkan();
            ResultActions afterClosing = listMentionedIn(member, MentionEntityType.KALKAN_PAGE, handbook);

            // Assert: the page is found only while Kalkan is open.
            whileOpen.andExpect(status().isOk());
            assertTargetNotFound(afterClosing);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "type=UNICORN&id=6b0e2f4a-1c3d-4e5f-8a9b-0c1d2e3f4a5b",
                "type=USER&id=not-a-uuid",
                "id=6b0e2f4a-1c3d-4e5f-8a9b-0c1d2e3f4a5b",
                "type=USER"})
        @DisplayName("A missing or malformed type or id is refused")
        void invalidQuery_isRefused(String query) throws Exception {
            // Arrange: a query with one wrong or missing parameter.
            MockHttpServletRequestBuilder request = get(MENTIONED_IN + "?" + query);

            // Act: the owner sends it.
            ResultActions answer = send(request, owner, null);

            // Assert
            answer.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath(ERROR_CODE).value(INVALID_FIELDS));
        }
    }

    @Nested
    @DisplayName("POST /mentions/resolve")
    class ResolveMentions {

        @Test
        @DisplayName("Readable items come back in the order asked, a repeated one once, with label, app and path")
        void repeatedItem_isResolvedOnceInTheOrderAsked() throws Exception {
            // Arrange: a page, and the member, who has no name and so is shown by email.
            UUID handbook = aPage(owner, "handbook");
            String page = item(MentionEntityType.KALKAN_PAGE, handbook);

            // Act: the owner asks for the page, the member and the page again.
            ResultActions answer = resolve(owner, page, item(MentionEntityType.USER, member.getId()), page);

            // Assert
            // The page comes first and once.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains(handbook.toString(), member.getId().toString())));
            // The page shows its title and links into Kalkan.
            answer.andExpect(jsonPath("$.data[0].type").value("KALKAN_PAGE"))
                    .andExpect(jsonPath("$.data[0].label").value("Title handbook"))
                    .andExpect(jsonPath("$.data[0].app").value("KALKAN"))
                    .andExpect(jsonPath("$.data[0].path").value("/pages/" + handbook));
            // The member belongs to no app and links nowhere.
            answer.andExpect(jsonPath("$.data[1].type").value("USER"))
                    .andExpect(jsonPath("$.data[1].label").value(member.getEmail()))
                    .andExpect(jsonPath("$.data[1].app").value(nullValue()))
                    .andExpect(jsonPath("$.data[1].path").value(""));
        }

        @Test
        @DisplayName("A guest gets the readable user; a page without a grant and an unknown id are left out")
        void unreadableItems_areLeftOut() throws Exception {
            // Arrange: a page the guest has no grant on.
            UUID ungranted = aPage(owner, "handbook");

            // Act: the guest asks for the member, that page and an id no page has.
            ResultActions answer = resolve(guest, item(MentionEntityType.USER, member.getId()),
                    item(MentionEntityType.KALKAN_PAGE, ungranted),
                    item(MentionEntityType.KALKAN_PAGE, UUID.randomUUID()));

            // Assert: only the member comes back.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains(member.getId().toString())));
        }

        @Test
        @DisplayName("Items of another organization are left out, also for an owner of both")
        void itemsOfAnotherOrganization_areLeftOut() throws Exception {
            // Arrange: a page and a person exist only in the owner's second organization.
            Organization otherOrganization = aSecondOrganizationOfTheOwner();
            UUID foreignPage = aPageOf(otherOrganization);
            User foreigner = newMember(otherOrganization, OrganizationMemberRole.MEMBER);

            // Act: the owner asks for both from the first organization.
            ResultActions answer = resolve(owner, item(MentionEntityType.KALKAN_PAGE, foreignPage),
                    item(MentionEntityType.USER, foreigner.getId()));

            // Assert
            answer.andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        @DisplayName("A granted page is left out once Kalkan is closed to the member")
        void itemOfAClosedApp_isLeftOut() throws Exception {
            // Arrange: the member may read a page.
            UUID handbook = aPage(owner, "handbook");
            grantView(handbook, member);

            // Act: the member resolves it before and after the organization takes Kalkan away.
            ResultActions whileOpen = resolve(member, item(MentionEntityType.KALKAN_PAGE, handbook));
            closeKalkan();
            ResultActions afterClosing = resolve(member, item(MentionEntityType.KALKAN_PAGE, handbook));

            // Assert: the page comes back only while Kalkan is open.
            whileOpen.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains(handbook.toString())));
            afterClosing.andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        @DisplayName("One hundred items are accepted")
        void oneHundredItems_areAccepted() throws Exception {
            // Arrange: 99 ids nobody has, and the member as the last item.
            List<String> items = unknownUsers(99);
            items.add(item(MentionEntityType.USER, member.getId()));

            // Act: the owner asks for all of them.
            ResultActions answer = send(post(RESOLVE), owner, bodyOf(items));

            // Assert: the one readable item comes back.
            answer.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains(member.getId().toString())));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.shrine.mention.controller.integration.MentionControllerIT#invalidBodies")
        @DisplayName("No items, too many items or an item without an id is refused")
        void invalidItems_areRefused(String situation, String body) throws Exception {
            // Act: the owner sends the body of this situation.
            ResultActions answer = send(post(RESOLVE), owner, body);

            // Assert
            answer.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath(ERROR_CODE).value(INVALID_FIELDS));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "{\"items\":[{\"type\":\"UNICORN\",\"id\":\"6b0e2f4a-1c3d-4e5f-8a9b-0c1d2e3f4a5b\"}]}",
                "{\"items\":[{\"type\":\"USER\",\"id\":\"not-a-uuid\"}]}"})
        @DisplayName("A type or id that cannot be read is refused as a bad request")
        void unreadableBody_isRefused(String body) throws Exception {
            // Act: the owner sends the body.
            ResultActions answer = send(post(RESOLVE), owner, body);

            // Assert
            answer.andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE).value("GEN_API_001"));
        }
    }

    @Nested
    @DisplayName("Reaching both endpoints")
    class ReachingBothEndpoints {

        @Test
        @DisplayName("A request without the organization header is refused")
        void withoutOrganizationHeader_isRefused() throws Exception {
            // Act: the signed-in owner names no organization.
            ResultActions list = mockMvc.perform(aListRequest().with(jwtOf(owner)));
            ResultActions resolve = mockMvc.perform(aResolveRequest().with(jwtOf(owner)));

            // Assert: both answers say the header is missing.
            list.andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE).value("GEN_API_007"));
            resolve.andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE).value("GEN_API_007"));
        }

        @Test
        @DisplayName("A request without a token is refused")
        void withoutToken_isUnauthorized() throws Exception {
            // Act: nobody is signed in, and the organization is named.
            ResultActions list = mockMvc.perform(
                    aListRequest().header("X-Organization-ID", organization.getId().toString()));
            ResultActions resolve = mockMvc.perform(
                    aResolveRequest().header("X-Organization-ID", organization.getId().toString()));

            // Assert
            list.andExpect(status().isUnauthorized());
            resolve.andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("The owner of another organization is refused")
        void ownerOfAnotherOrganization_isRefused() throws Exception {
            // Arrange: a person who owns another organization and is no member of this one.
            User stranger = newMember(createOrganization(), OrganizationMemberRole.OWNER);

            // Act: they name this organization.
            ResultActions list = send(aListRequest(), stranger, null);
            ResultActions resolve = send(aResolveRequest(), stranger, null);

            // Assert: both answers say they are not a member.
            list.andExpect(status().isForbidden()).andExpect(jsonPath(ERROR_CODE).value("ORG_SEC_001"));
            resolve.andExpect(status().isForbidden()).andExpect(jsonPath(ERROR_CODE).value("ORG_SEC_001"));
        }
    }

    // The bodies whose items break a rule, each with the situation it stands for.
    static List<Arguments> invalidBodies() {
        return List.of(
                Arguments.of("no item", "{\"items\":[]}"),
                Arguments.of("101 items", bodyOf(unknownUsers(101))),
                Arguments.of("items left out", "{}"),
                Arguments.of("an item without an id", "{\"items\":[{\"type\":\"USER\"}]}"));
    }

    // A valid question about the member, without a caller and without an organization.
    private MockHttpServletRequestBuilder aListRequest() {
        return get(MENTIONED_IN).param("type", "USER").param("id", member.getId().toString());
    }

    // A valid request to resolve the member, without a caller and without an organization.
    private MockHttpServletRequestBuilder aResolveRequest() {
        return post(RESOLVE).contentType(MediaType.APPLICATION_JSON)
                .content(bodyOf(List.of(item(MentionEntityType.USER, member.getId()))));
    }

    private ResultActions listMentionedIn(User caller, MentionEntityType type, UUID id) throws Exception {
        return send(get(MENTIONED_IN).param("type", type.name()).param("id", id.toString()), caller, null);
    }

    private ResultActions resolve(User caller, String... items) throws Exception {
        return send(post(RESOLVE), caller, bodyOf(List.of(items)));
    }

    private static String item(MentionEntityType type, UUID id) {
        return "{\"type\":\"" + type.name() + "\",\"id\":\"" + id + "\"}";
    }

    private static String bodyOf(List<String> items) {
        return "{\"items\":[" + String.join(",", items) + "]}";
    }

    // Items of users that do not exist.
    private static List<String> unknownUsers(int amount) {
        List<String> items = new ArrayList<>();
        // Every item gets an id of its own, so none is dropped as a repeat.
        for (int number = 0; number < amount; number++) {
            items.add(item(MentionEntityType.USER, UUID.randomUUID()));
        }
        return items;
    }

    // Every unreadable target answers the same, so the caller cannot tell why.
    private static void assertTargetNotFound(ResultActions answer) throws Exception {
        answer.andExpect(status().isNotFound()).andExpect(jsonPath(ERROR_CODE).value(TARGET_NOT_FOUND));
    }

    // A root page of the test organization, titled "Title " plus the slug.
    private UUID aPage(User author, String slug) throws Exception {
        return UUID.fromString(createdId(author, null, slug));
    }

    // Another organization with every app open, which the owner of the test organization owns as well.
    private Organization aSecondOrganizationOfTheOwner() {
        Organization otherOrganization = createOrganization();
        grantEveryAppToEveryone(otherOrganization);
        createMember(otherOrganization, owner, OrganizationMemberRole.OWNER, OrganizationMemberStatus.ACTIVE);
        return otherOrganization;
    }

    // A page the owner creates in the other organization.
    private UUID aPageOf(Organization otherOrganization) throws Exception {
        String response = send(post(PAGES), owner, otherOrganization.getId(), createBody(null, "handbook"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String pageId = JsonPath.read(response, "$.data.id");
        return UUID.fromString(pageId);
    }

    // Grants VIEW on a root page to one person, in place of every earlier grant.
    private void grantView(UUID pageId, User reader) throws Exception {
        send(put(PAGES + "/{id}/permissions", pageId.toString()), owner,
                "[{\"userId\":\"" + reader.getId() + "\",\"level\":\"VIEW\"}]").andExpect(status().isOk());
    }

    // Takes Kalkan away from everyone but the owners of the test organization; page grants stay.
    private void closeKalkan() {
        jdbcTemplate.update("UPDATE shrine.organization_app_grants SET deleted = TRUE WHERE organization_id = ? "
                + "AND app = 'KALKAN'::shrine_app_grant_app_enum", organization.getId());
    }

    // A mention of the member in the test organization.
    private void saveMentionOfTheMember(MentionEntityType sourceType, UUID sourceId, String mentionedAt) {
        saveMention(organization, sourceType, sourceId, member.getId(), mentionedAt);
    }

    // Saving sets the creation time to now, so the wanted time is written to the row afterwards.
    private void saveMention(Organization mentionOrganization, MentionEntityType sourceType, UUID sourceId,
                             UUID mentionedUserId, String mentionedAt) {
        EntityMention mention = entityMentionRepository.saveAndFlush(EntityMention.builder()
                .organizationId(mentionOrganization.getId())
                .sourceType(sourceType)
                .sourceId(sourceId)
                .targetType(MentionEntityType.USER)
                .targetId(mentionedUserId)
                .build());
        jdbcTemplate.update("UPDATE shrine.entity_mentions SET created_at = ? WHERE id = ?",
                Timestamp.from(Instant.parse(mentionedAt)), mention.getId());
    }
}
