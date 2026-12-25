package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.support.RequestStatements;

/**
 * Purpose:
 * Proves the space list over HTTP: a member sees the spaces they read and not the others, an admin sees
 * every space with member false where they do not read it and with the assigned organization group names,
 * a member never sees those names, and the member list of a space answers 404 to a member who does not
 * read it and to anyone for an unknown space, while an admin outside a space sees its readers. A list of
 * five spaces runs as many statements as a list of two.
 * Proves the named members: an admin gets the users named on a space and not those only a group reaches,
 * and a member gets none.
 * Proves the writes: an admin creates a space that a named member then lists, renames it, and deletes it
 * only once it holds no channel, after which the member no longer lists it; a member may not create one.
 * A rename based on an outdated version answers 409, and two renames in a row each based on the version
 * the previous one answered both pass.
 * A create past 50 spaces, naming a non-member or a member without Chat, with a blank name or with a null
 * member ID is refused, and an unknown space answers 404 to a rename and a delete.
 * Proves the member writes: an admin names members, agents included, and a request that names a user twice
 * or a stranger, a member without Chat, a null user ID or an unknown space is handled; an admin takes a
 * member off, a member leaves but may not take off someone else, a member reached through a group keeps
 * the space, and a space the caller does not see answers 404.
 * Proves the organization groups: assigning a group answers the space with it, a group member lists a
 * space once an admin assigns the group and no longer lists it once the group is taken off, a group not
 * assigned answers 404, a group of another organization, a deleted one or a null group ID is not
 * assigned, a space past 50 groups is refused, and a member may not assign a group.
 *
 * Bigger picture:
 * The space rail of the Chat client is built from this list, so a space must never reach a user who
 * neither reads it nor owns or administers the organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@DisplayName("Chat space list and writes")
class ChatSpaceIT extends AbstractTenantIT {

    // Filler spaces start after the board and team spaces, so the order stays unambiguous.
    private static final int FIRST_FILLER_POSITION = 10;
    // A slug suffix this long keeps test channel slugs unique and short.
    private static final int SLUG_SUFFIX_LENGTH = 8;

    private Tenant tenant;
    private UUID organizationId;
    private UUID boardSpaceId;
    private UUID teamSpaceId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        boardSpaceId = insertSpace("Board", 5);
        teamSpaceId = insertSpace("Team", 6);
        // The member is named on the team space, which also carries a custom group.
        jdbcTemplate.update("INSERT INTO kazan.chat_space_members (space_id, user_id) VALUES (?, ?)",
                teamSpaceId, tenant.member().getUser().getId());
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organization_groups (id, organization_id, name, type) "
                + "VALUES (?, ?, 'Developers', 'CUSTOM'::shrine_organization_group_type_enum)", groupId,
                organizationId);
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (space_id, group_id) VALUES (?, ?)",
                teamSpaceId, groupId);
    }

    private UUID insertSpace(String name, int position) {
        UUID spaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, ?, ?, ?)",
                spaceId, name, position, organizationId);
        return spaceId;
    }

    /**
     * Inserts a space with a named reader, a space group and a custom group, so that every per-space
     * lookup of the list would show in its statement count.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private void insertSpaceWithReadersAndGroups(String name, int position) {
        UUID spaceId = insertSpace(name, position);
        jdbcTemplate.update("INSERT INTO kazan.chat_space_members (space_id, user_id) VALUES (?, ?)",
                spaceId, tenant.member().getUser().getId());
        jdbcTemplate.update("INSERT INTO kazan.chat_space_groups (id, name, position, space_id, organization_id) "
                + "VALUES (?, ?, 0, ?, ?)", UUID.randomUUID(), name + " group", spaceId, organizationId);
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organization_groups (id, organization_id, name, type) "
                + "VALUES (?, ?, ?, 'CUSTOM'::shrine_organization_group_type_enum)", groupId, organizationId,
                name + " team");
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (space_id, group_id) VALUES (?, ?)",
                spaceId, groupId);
    }

    /**
     * Lists the spaces as the admin and counts the SQL statements the listing ran.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private long countStatementsOfListing(int amount) throws Exception {
        // Only the listing's own statements count, not those of a scheduled job that runs beside it.
        return RequestStatements.ranBy(() ->
                mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.admin().getUser()), null))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.length()").value(amount))).size();
    }

    @Test
    @DisplayName("A member lists the spaces they read, without organization group names")
    void member_listsTheSpacesTheyRead() throws Exception {
        // Arrange: the member is named on the team space only, as set up above.

        // Act and Assert: the team space is listed as read, with one reader and no group names; the board is not.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(teamSpaceId.toString())))
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(boardSpaceId.toString()))))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].member").value(contains(true)))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].memberCount").value(contains(1)))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].organizationGroups[*]").isEmpty())
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].memberIds[*]").isEmpty());
    }

    @Test
    @DisplayName("An admin gets the users named on a space, without a reader that only a group reaches")
    void admin_getsOnlyTheNamedMembers() throws Exception {
        // Arrange: the admin reads the team space through a custom group only
        UUID groupId = insertCustomGroup(organizationId, "Directors", tenant.admin().getUser().getId());
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (space_id, group_id) VALUES (?, ?)",
                teamSpaceId, groupId);

        // Act and Assert: the team space counts both readers but names only the member, and the board space nobody
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].memberCount").value(contains(2)))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].memberIds[*]")
                        .value(contains(tenant.member().getUser().getId().toString())))
                .andExpect(jsonPath("$.data[?(@.id == '" + boardSpaceId + "')].memberIds[*]").isEmpty());
    }

    @Test
    @DisplayName("An admin lists every space, with member false and the organization group names")
    void admin_listsEverySpaceWithGroupNames() throws Exception {
        // Arrange: the admin is named on neither space.

        // Act and Assert: both spaces are listed, the board with member false and the team with its group name.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(boardSpaceId.toString())))
                .andExpect(jsonPath("$.data[?(@.id == '" + boardSpaceId + "')].member").value(contains(false)))
                .andExpect(jsonPath("$.data[?(@.id == '" + teamSpaceId + "')].organizationGroups[*].name")
                        .value(contains("Developers")));
    }

    @Test
    @DisplayName("The member list of a space the caller does not read answers 404 with the space code")
    void membersOfAnUnreadSpace_areNotFound() throws Exception {
        // Arrange: the member reads the board space neither by name nor through a group.

        // Act and Assert: its member list answers as a missing space.
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", boardSpaceId.toString()),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }

    // The admin creates a space naming one member, and gets its id back.
    private String createSpaceAsAdmin(String name, UUID memberId) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post("/chat/spaces"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"" + name + "\",\"memberIds\":[\"" + memberId + "\"],\"groupIds\":[]}"))
                .andExpect(status().isCreated())
                .andReturn();
        return read(result, "$.data.id");
    }

    @Test
    @DisplayName("A space an admin creates with a member is listed to that member, after the existing spaces")
    void createdSpace_isListedToItsNamedMember() throws Exception {
        // Act: the admin creates a space with a padded name and names the member.
        String spaceId = createSpaceAsAdmin("  Engineering ", tenant.member().getUser().getId());

        // Assert: the member lists it trimmed, after the team space, with the admin and the member as readers.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + spaceId + "')].name").value(contains("Engineering")))
                .andExpect(jsonPath("$.data[?(@.id == '" + spaceId + "')].position").value(contains(7)))
                .andExpect(jsonPath("$.data[?(@.id == '" + spaceId + "')].memberCount").value(contains(2)));
    }

    @Test
    @DisplayName("A member may not create a space")
    void member_mayNotCreateASpace() throws Exception {
        // Act and Assert: the member's create is refused by role.
        mockMvc.perform(in(tenant, post("/chat/spaces"), jwtOf(tenant.member().getUser()),
                        "{\"name\":\"Mine\",\"memberIds\":[],\"groupIds\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    @Test
    @DisplayName("An admin renames a space")
    void admin_renamesASpace() throws Exception {
        // Act and Assert: the rename based on the stored version answers the space with its new name and version.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Directors\",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Directors"))
                .andExpect(jsonPath("$.data.version").value(1));
    }

    @Test
    @DisplayName("A rename based on an outdated version answers 409 and keeps the newer name")
    void outdatedVersion_isConflictForRename() throws Exception {
        // Arrange: another admin renamed the space since this client read version 0.
        jdbcTemplate.update("UPDATE kazan.chat_spaces SET name = ?, version = 1 WHERE id = ?", "Owners",
                boardSpaceId);

        // Act and Assert: the rename from the old copy is refused with the outdated-version code.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Directors\",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_049"));
        // Assert: the newer name is kept.
        String storedName = jdbcTemplate.queryForObject("SELECT name FROM kazan.chat_spaces WHERE id = ?",
                String.class, boardSpaceId);
        assertEquals("Owners", storedName);
    }

    @Test
    @DisplayName("Two renames in a row, each based on the version the previous one answered, both pass")
    void secondRename_withTheReturnedVersion_passes() throws Exception {
        // Arrange: a first rename answers the raised version.
        String body = mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId),
                        jwtOf(tenant.admin().getUser()), "{\"name\":\"Directors\",\"version\":0}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Integer returnedVersion = JsonPath.read(body, "$.data.version");

        // Act and Assert: a second rename based on that version passes and raises it again.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Owners\",\"version\":" + returnedVersion + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Owners"))
                .andExpect(jsonPath("$.data.version").value(returnedVersion + 1));
    }

    @Test
    @DisplayName("An organization with 50 spaces gets no further space")
    void spaceLimitReached_isRefused() throws Exception {
        // Arrange: besides its own spaces the organization gets as many more as the limit allows, so it is over it.
        for (int position = FIRST_FILLER_POSITION; position < FIRST_FILLER_POSITION
                + ChatConstant.MAX_SPACES_PER_ORGANIZATION; position++) {
            insertSpace("Filler " + position, position);
        }

        // Act and Assert: the create is refused with the limit code.
        mockMvc.perform(in(tenant, post("/chat/spaces"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"One more\",\"memberIds\":[],\"groupIds\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_121"));
    }

    @Test
    @DisplayName("A space that names a user who is no member of the organization is refused")
    void namingAStranger_isRefused() throws Exception {
        // Arrange: a user ID that names no member of the organization.
        UUID strangerId = UUID.randomUUID();

        // Act and Assert: the create is refused with the space member code.
        mockMvc.perform(in(tenant, post("/chat/spaces"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Mine\",\"memberIds\":[\"" + strangerId + "\"],\"groupIds\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_122"));
    }

    @Test
    @DisplayName("A space that names a member who may not open Chat is refused")
    void namingAMemberWithoutChat_isRefused() throws Exception {
        // Arrange: without an Everyone group the owner holds every app by role and the member none.
        Tenant bare = newTenantWithoutGrants();

        // Act and Assert: the create is refused with the app access code.
        mockMvc.perform(in(bare, post("/chat/spaces"), jwtOf(bare.owner().getUser()),
                        "{\"name\":\"Mine\",\"memberIds\":[\"" + bare.member().getUser().getId() + "\"],\"groupIds\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("APP_VAL_002"));
    }

    @Test
    @DisplayName("A blank space name is refused")
    void blankName_isRefused() throws Exception {
        // Act and Assert: the create is refused by the request validation.
        mockMvc.perform(in(tenant, post("/chat/spaces"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"  \",\"memberIds\":[],\"groupIds\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("A null entry among the member IDs is refused by the request validation")
    void nullMemberId_isRefused() throws Exception {
        // Act and Assert: the create is refused before any membership lookup.
        mockMvc.perform(in(tenant, post("/chat/spaces"), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Mine\",\"memberIds\":[null],\"groupIds\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("Renaming an unknown space answers 404 with the space code")
    void unknownSpace_isNotFoundForRename() throws Exception {
        // Arrange: a space ID that names no space of the organization.
        UUID unknownSpaceId = UUID.randomUUID();

        // Act and Assert: the rename answers as a missing space.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + unknownSpaceId), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Directors\",\"version\":0}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }

    @Test
    @DisplayName("Deleting an unknown space answers 404 with the space code")
    void unknownSpace_isNotFoundForDelete() throws Exception {
        // Arrange: a space ID that names no space of the organization.
        UUID unknownSpaceId = UUID.randomUUID();

        // Act and Assert: the delete answers as a missing space.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + unknownSpaceId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }

    // Puts one live General channel into the space and returns its id.
    private UUID insertChannelInto(String spaceId) {
        UUID channelId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id, space_id) VALUES (?, 'Temp', ?, 'TEXT', 'GENERAL', 'PUBLIC', ?, ?::uuid)",
                channelId, "temp-" + uniqueSuffix().substring(0, SLUG_SUFFIX_LENGTH), organizationId, spaceId);
        return channelId;
    }

    @Test
    @DisplayName("A space that holds a live channel is not deleted")
    void spaceWithALiveChannel_isNotDeleted() throws Exception {
        // Arrange: a new space that holds one live channel.
        String spaceId = createSpaceAsAdmin("Temporary", tenant.member().getUser().getId());
        insertChannelInto(spaceId);

        // Act and Assert: the delete is refused with the not-empty code.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + spaceId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_045"));
    }

    @Test
    @DisplayName("A space whose channels are all deleted is deleted, and its member no longer lists it")
    void spaceWithoutLiveChannels_isDeletedAndLeavesTheMemberList() throws Exception {
        // Arrange: a new space whose only channel was deleted.
        String spaceId = createSpaceAsAdmin("Temporary", tenant.member().getUser().getId());
        UUID channelId = insertChannelInto(spaceId);
        jdbcTemplate.update("UPDATE kazan.chat_channels SET deleted = true WHERE id = ?", channelId);

        // Act: the admin deletes the space.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + spaceId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        // Assert: the member's space list no longer holds it.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(spaceId))));
    }

    @Test
    @DisplayName("An admin names a member on a space, and naming the member again keeps one row")
    void addedMember_gainsTheSpaceOnce() throws Exception {
        // Arrange: the member is named on the team space only, as set up above.
        String body = "{\"userIds\":[\"" + tenant.member().getUser().getId() + "\"]}";

        // Act: the admin names the member on the board space twice.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/members"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(boardSpaceId.toString()));
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/members"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isOk());

        // Assert: the member lists the board space, with the member as its one reader.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + boardSpaceId + "')].memberCount").value(contains(1)));
    }

    @Test
    @DisplayName("An admin names an agent on a space, which then lists the agent among its readers")
    void addedAgent_readsTheSpace() throws Exception {
        // Arrange: an agent of the organization that may open Chat and reads no space yet.
        String agentId = createAgent(tenant, "Scout", AgentFlow.API, AgentProvider.OPENAI, "CHAT");

        // Act: the admin names the agent on the board space.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/members"), jwtOf(tenant.admin().getUser()),
                        "{\"userIds\":[\"" + agentId + "\"]}"))
                .andExpect(status().isOk());

        // Assert: the board space's reader list, agents included, shows the agent.
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", boardSpaceId.toString())
                                .param("includeAgents", "true"), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].userId").value(hasItem(agentId)));
    }

    @Test
    @DisplayName("Naming a user who is no member of the organization on a space is refused")
    void addingAStranger_isRefused() throws Exception {
        // Arrange: a user ID that names no member of the organization.
        UUID strangerId = UUID.randomUUID();

        // Act and Assert: the request is refused with the space member code.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/members"), jwtOf(tenant.admin().getUser()),
                        "{\"userIds\":[\"" + strangerId + "\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_122"));
    }

    @Test
    @DisplayName("Naming a member who may not open Chat on a space is refused")
    void addingAMemberWithoutChat_isRefused() throws Exception {
        // Arrange: without an Everyone group the member holds no app; the organization has one space.
        Tenant bare = newTenantWithoutGrants();
        UUID bareSpaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, ?, ?, ?)",
                bareSpaceId, "Bare", 1, bare.organization().getId());

        // Act and Assert: the request is refused with the app access code.
        mockMvc.perform(in(bare, put("/chat/spaces/" + bareSpaceId + "/members"), jwtOf(bare.owner().getUser()),
                        "{\"userIds\":[\"" + bare.member().getUser().getId() + "\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("APP_VAL_002"));
    }

    @Test
    @DisplayName("Naming users on an unknown space answers 404 with the space code")
    void addingToAnUnknownSpace_isNotFound() throws Exception {
        // Arrange: a space ID that names no space of the organization.
        UUID unknownSpaceId = UUID.randomUUID();

        // Act and Assert: the request answers as a missing space.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + unknownSpaceId + "/members"),
                        jwtOf(tenant.admin().getUser()), "{\"userIds\":[\"" + tenant.member().getUser().getId()
                                + "\"]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }

    @Test
    @DisplayName("A null entry among the user IDs of a member add is refused by the request validation")
    void nullUserIdOnMemberAdd_isRefused() throws Exception {
        // Act and Assert: the add is refused before any membership lookup.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/members"), jwtOf(tenant.admin().getUser()),
                        "{\"userIds\":[null]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("A member an admin takes off a space no longer lists it")
    void removedMember_losesTheSpace() throws Exception {
        // Arrange: the member is named on the team space and in none of its groups.

        // Act: the admin takes the member off the team space.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + teamSpaceId + "/members/"
                        + tenant.member().getUser().getId()), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        // Assert: the member no longer lists the team space.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(teamSpaceId.toString()))));
    }

    @Test
    @DisplayName("A member may not take someone else off a space")
    void memberRemovingSomeoneElse_isForbidden() throws Exception {
        // Arrange: the member is named on the team space; the admin is not.

        // Act and Assert: taking off the admin is refused with the removal code.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + teamSpaceId + "/members/"
                        + tenant.admin().getUser().getId()), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_016"));
    }

    @Test
    @DisplayName("A member who leaves a space no longer lists it")
    void leavingMember_losesTheSpace() throws Exception {
        // Arrange: the member is named on the team space and in none of its groups.

        // Act: the member takes themselves off the team space.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + teamSpaceId + "/members/"
                        + tenant.member().getUser().getId()), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());

        // Assert: the member no longer lists the team space.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(teamSpaceId.toString()))));
    }

    @Test
    @DisplayName("A member reached through a group keeps the space after leaving its list")
    void groupReader_keepsTheSpaceAfterLeaving() throws Exception {
        // Arrange: the member is also in the team space's custom group.
        jdbcTemplate.update("INSERT INTO shrine.organization_group_members (group_id, user_id) "
                + "SELECT group_id, ? FROM kazan.chat_space_organization_groups WHERE space_id = ?",
                tenant.member().getUser().getId(), teamSpaceId);

        // Act: the member leaves the team space's list.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + teamSpaceId + "/members/"
                        + tenant.member().getUser().getId()), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());

        // Assert: the member still lists the team space.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(teamSpaceId.toString())));
    }

    @Test
    @DisplayName("Leaving a space the member does not see answers 404 with the space code")
    void leavingAnUnseenSpace_isNotFound() throws Exception {
        // Arrange: the member reads the board space neither by name nor through a group.

        // Act and Assert: the removal answers as a missing space.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + boardSpaceId + "/members/"
                        + tenant.member().getUser().getId()), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }

    @Test
    @DisplayName("An admin lists the readers of a space the admin does not read")
    void membersOfASpace_areListedToAnAdminOutsideIt() throws Exception {
        // Arrange: the admin is named on neither space; the member is named on the team space.

        // Act and Assert: the member list of the team space shows its named reader.
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", teamSpaceId.toString()),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].userId").value(contains(tenant.member().getUser().getId().toString())));
    }

    @Test
    @DisplayName("The member list of an unknown space answers 404 with the space code, even for an admin")
    void membersOfAnUnknownSpace_areNotFound() throws Exception {
        // Arrange: a space ID that names no space of the organization.
        UUID unknownSpaceId = UUID.randomUUID();

        // Act and Assert: the member list answers as a missing space.
        mockMvc.perform(in(tenant, get("/chat/members").param("spaceId", unknownSpaceId.toString()),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }

    @Test
    @DisplayName("Assigning a group answers the space with the group among its organization groups")
    void assigningAGroup_answersTheSpaceWithTheGroup() throws Exception {
        // Arrange: a custom group of the organization that holds the member.
        UUID groupId = insertCustomGroup(organizationId, "Directors", tenant.member().getUser().getId());

        // Act and Assert: the admin assigns the group and gets the space with it.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.admin().getUser()), "{\"groupIds\":[\"" + groupId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(boardSpaceId.toString()))
                .andExpect(jsonPath("$.data.organizationGroups[*].name").value(contains("Directors")));
    }

    @Test
    @DisplayName("A group member lists a space once an admin assigns the group")
    void groupMember_gainsTheSpaceWithTheGroup() throws Exception {
        // Arrange: a custom group holds the member, who reads the board space by no path.
        UUID groupId = insertCustomGroup(organizationId, "Directors", tenant.member().getUser().getId());

        // Act: the admin assigns the group to the board space.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.admin().getUser()), "{\"groupIds\":[\"" + groupId + "\"]}"))
                .andExpect(status().isOk());

        // Assert: the member lists the board space.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(hasItem(boardSpaceId.toString())));
    }

    @Test
    @DisplayName("A group member no longer lists a space once an admin takes the group off it")
    void groupMember_losesTheSpaceWithTheGroup() throws Exception {
        // Arrange: the member reads the board space only through a custom group assigned to it.
        UUID groupId = insertCustomGroup(organizationId, "Directors", tenant.member().getUser().getId());
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (space_id, group_id) VALUES (?, ?)",
                boardSpaceId, groupId);

        // Act: the admin takes the group off the board space.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + boardSpaceId + "/organization-groups/" + groupId),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        // Assert: the member no longer lists the board space.
        mockMvc.perform(in(tenant, get("/chat/spaces"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(not(hasItem(boardSpaceId.toString()))));
    }

    @Test
    @DisplayName("Taking off a group that is not assigned to the space answers 404 with the group code")
    void unassignedGroup_isNotFound() throws Exception {
        // Arrange: a custom group of the organization that the board space does not carry.
        UUID groupId = insertCustomGroup(organizationId, "Directors", tenant.member().getUser().getId());

        // Act and Assert: taking it off answers as a group not assigned.
        mockMvc.perform(in(tenant, delete("/chat/spaces/" + boardSpaceId + "/organization-groups/" + groupId),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_035"));
    }

    @Test
    @DisplayName("A group of another organization is not assigned")
    void foreignGroup_isNotAssigned() throws Exception {
        // Arrange: a group of another organization.
        Tenant other = newTenant();
        UUID foreignGroupId = insertCustomGroup(other.organization().getId(), "Outsiders",
                other.member().getUser().getId());

        // Act and Assert: the group answers as missing.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.admin().getUser()), "{\"groupIds\":[\"" + foreignGroupId + "\"]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("APP_NOT_001"));
        assertThat(countGroupsOnTheBoardSpace()).isZero();
    }

    @Test
    @DisplayName("A deleted group is not assigned")
    void deletedGroup_isNotAssigned() throws Exception {
        // Arrange: a deleted group of this organization.
        UUID deletedGroupId = insertCustomGroup(organizationId, "Former", tenant.member().getUser().getId());
        jdbcTemplate.update("UPDATE shrine.organization_groups SET deleted = true WHERE id = ?", deletedGroupId);

        // Act and Assert: the group answers as missing.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.admin().getUser()), "{\"groupIds\":[\"" + deletedGroupId + "\"]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("APP_NOT_001"));
        assertThat(countGroupsOnTheBoardSpace()).isZero();
    }

    @Test
    @DisplayName("A null entry among the group IDs is refused by the request validation")
    void nullGroupId_isRefused() throws Exception {
        // Act and Assert: the assignment is refused before any group lookup.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.admin().getUser()), "{\"groupIds\":[null]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        assertThat(countGroupsOnTheBoardSpace()).isZero();
    }

    @Test
    @DisplayName("A group past the 50 a space carries is refused with the group limit code")
    void groupPastTheLimit_isRefused() throws Exception {
        // Arrange: the board space carries as many live groups as the limit allows.
        jdbcTemplate.update("INSERT INTO shrine.organization_groups (id, organization_id, name, type) "
                + "SELECT gen_random_uuid(), ?, 'Group ' || n, 'CUSTOM'::shrine_organization_group_type_enum "
                + "FROM generate_series(1, ?) n", organizationId, ChatConstant.MAX_ORGANIZATION_GROUPS_PER_SPACE);
        jdbcTemplate.update("INSERT INTO kazan.chat_space_organization_groups (id, space_id, group_id, created_at, "
                + "updated_at) SELECT gen_random_uuid(), ?, id, now(), now() FROM shrine.organization_groups "
                + "WHERE organization_id = ? AND name LIKE 'Group %'", boardSpaceId, organizationId);
        UUID groupId = insertCustomGroup(organizationId, "One too many", tenant.member().getUser().getId());

        // Act and Assert: the 51st group is refused.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.admin().getUser()), "{\"groupIds\":[\"" + groupId + "\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_123"));
    }

    @Test
    @DisplayName("A member may not assign an organization group to a space")
    void member_mayNotAssignAGroup() throws Exception {
        // Arrange: the member is neither owner nor admin.

        // Act and Assert: the assignment is forbidden.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + boardSpaceId + "/organization-groups"),
                        jwtOf(tenant.member().getUser()), "{\"groupIds\":[\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    /**
     * A space shows its reader count, its space groups and its organization groups, so these are read for
     * the whole list at once, never one space at a time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Test
    @DisplayName("A list of 2 and a list of 5 spaces with readers and groups run the same number of statements")
    void listSpaces_twoAndFiveSpaces_runTheSameNumberOfStatements() throws Exception {
        // Arrange: the two spaces of the setup; the first call warms the plan caches and the connection pool.
        countStatementsOfListing(2);
        long statementsForTwo = countStatementsOfListing(2);
        // Three more spaces, each with a named reader, a space group and an organization group.
        for (int index = 0; index < 3; index++) {
            insertSpaceWithReadersAndGroups("Space " + index, 10 + index);
        }

        // Act: the admin lists the five spaces.
        long statementsForFive = countStatementsOfListing(5);

        // Assert: the longer list runs no more statements.
        assertEquals(statementsForTwo, statementsForFive, "statements for 5 vs 2 spaces");
    }

    // How many organization groups the board space carries.
    private int countGroupsOnTheBoardSpace() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM kazan.chat_space_organization_groups WHERE space_id = ?", Integer.class,
                boardSpaceId);
    }

    // A live custom group of the given organization with the given user as its one member.
    private UUID insertCustomGroup(UUID groupOrganizationId, String name, UUID memberId) {
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shrine.organization_groups (id, organization_id, name, type) "
                + "VALUES (?, ?, ?, 'CUSTOM'::shrine_organization_group_type_enum)", groupId, groupOrganizationId,
                name);
        jdbcTemplate.update("INSERT INTO shrine.organization_group_members (group_id, user_id) VALUES (?, ?)",
                groupId, memberId);
        return groupId;
    }
}
