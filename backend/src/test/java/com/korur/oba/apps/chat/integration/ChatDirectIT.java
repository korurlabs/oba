package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Direct messages, group chats and forwarding against the real schema and the whole request chain:
 * that a direct conversation stays one per pair and invisible to everyone outside it (owners and
 * admins included), that its messages count as notifications while the group's system messages do
 * not count at all, that only a group's owner manages it and ownership moves on when the owner
 * leaves, and that a forwarded copy notifies nobody it names.
 */
class ChatDirectIT extends AbstractTenantIT {

    private Tenant tenant;
    private RequestPostProcessor owner;
    private RequestPostProcessor admin;
    private RequestPostProcessor member;
    private String ownerId;
    private String adminId;
    private String memberId;
    private OrganizationMember extra;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        owner = jwtOf(tenant.owner().getUser());
        admin = jwtOf(tenant.admin().getUser());
        member = jwtOf(tenant.member().getUser());
        ownerId = tenant.owner().getUser().getId().toString();
        adminId = tenant.admin().getUser().getId().toString();
        memberId = tenant.member().getUser().getId().toString();
        extra = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.MEMBER);
    }

    // ── Direct messages ──────────────────────────────────────────────────────

    @Test
    void openDirect_fromBothSides_isOneConversationThatNobodyElseSeesOrReaches() throws Exception {
        // Act
        String channelId = openDirect(member, adminId);
        String again = openDirect(admin, memberId);

        // Assert
        assertEquals(channelId, again);
        mockMvc.perform(in(tenant, get("/kazan/chat/direct/" + channelId), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("ONE_TO_ONE"))
                .andExpect(jsonPath("$.data.ownerId").doesNotExist())
                .andExpect(jsonPath("$.data.memberIds", hasSize(2)))
                .andExpect(jsonPath("$.data.lastMessage").doesNotExist());
        // The organization's owner neither lists nor reads nor manages it.
        mockMvc.perform(in(tenant, get("/kazan/chat/channels"), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", not(hasItem(channelId))));
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", channelId), owner, null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, put("/kazan/chat/channels/" + channelId), owner,
                        "{\"name\":\"taken\",\"visibility\":\"PUBLIC\",\"purpose\":\"GENERAL\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, get("/kazan/chat/direct/" + channelId), owner, null))
                .andExpect(status().isNotFound());
    }

    @Test
    void openDirect_withOneself_answers422() throws Exception {
        mockMvc.perform(in(tenant, post("/kazan/chat/direct"), member, "{\"userId\":\"" + memberId + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_064"));
    }

    @Test
    void openDirect_withAGuest_answers422() throws Exception {
        String guestId = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.GUEST)
                .getUser().getId().toString();

        mockMvc.perform(in(tenant, post("/kazan/chat/direct"), member, "{\"userId\":\"" + guestId + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_064"));
    }

    @Test
    @DisplayName("A person who cannot open Chat is refused with APP_VAL_002 and no conversation is stored")
    void openDirect_withAPersonWithoutChat_answers422AndStoresNothing() throws Exception {
        // Arrange: without an Everyone group the owner holds every app by role and the member none
        Tenant bare = newTenantWithoutGrants();
        UUID memberUserId = bare.member().getUser().getId();

        // Act and assert
        mockMvc.perform(in(bare, post("/chat/direct"), jwtOf(bare.owner().getUser()),
                        "{\"userId\":\"" + memberUserId + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("APP_VAL_002"));
        assertEquals(0L, count("SELECT count(*) FROM kazan.chat_channel_members WHERE user_id = ?::uuid",
                memberUserId.toString()));
    }

    @Test
    @DisplayName("A person who may open Chat but not Kazan is put in a direct conversation")
    void openDirect_withAPersonWithChatButNotKazan_opensTheConversation() throws Exception {
        // Arrange: the member of a tenant without an Everyone group gets a Chat grant and nothing else
        Tenant bare = newTenantWithoutGrants();
        UUID memberUserId = bare.member().getUser().getId();
        jdbcTemplate.update("INSERT INTO shrine.organization_app_grants (organization_id, app, user_id) "
                + "VALUES (?, 'CHAT'::shrine_app_grant_app_enum, ?)", bare.organization().getId(), memberUserId);

        // Act and assert
        mockMvc.perform(in(bare, post("/chat/direct"), jwtOf(bare.owner().getUser()),
                        "{\"userId\":\"" + memberUserId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberIds", hasItem(memberUserId.toString())));
    }

    @Test
    void directMessage_notifiesTheOtherAndLeadsTheirInbox() throws Exception {
        // Arrange
        String channelId = openDirect(member, adminId);

        // Act
        send(member, channelId, "Lunch at noon?");

        // Assert
        mockMvc.perform(in(tenant, get("/kazan/chat/unread"), admin, null))
                .andExpect(jsonPath("$.data.channels[?(@.id == '" + channelId + "')].unread").value(hasItem(1)))
                .andExpect(jsonPath("$.data.channels[?(@.id == '" + channelId + "')].mentionCount")
                        .value(hasItem(1)));
        mockMvc.perform(in(tenant, get("/kazan/chat/direct"), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(channelId))
                .andExpect(jsonPath("$.data[0].lastMessage.content").value("Lunch at noon?"))
                .andExpect(jsonPath("$.data[0].users['" + memberId + "']").exists());
    }

    @Test
    void directMessage_mentionOfSomeoneOutside_isRefusedAndTellsThemNothing() throws Exception {
        // Arrange: A (member) writes to B (admin) and tags C (owner), who is not in the conversation.
        String channelId = openDirect(member, adminId);
        MockMultipartFile message = new MockMultipartFile("message", "", MediaType.APPLICATION_JSON_VALUE,
                ("{\"content\":\"Look at this <@" + ownerId + ">\",\"channelId\":\"" + channelId
                        + "\",\"clientNonce\":\"" + UUID.randomUUID() + "\"}").getBytes());

        // Act and assert: refused, so nothing is stored that could notify C.
        mockMvc.perform(multipart("/kazan/chat/messages").file(message)
                        .with(member).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_044"));
        assertEquals(0L, count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ?::uuid", channelId));
        assertEquals(0L, count("SELECT count(*) FROM kazan.chat_message_mentions WHERE user_id = ?::uuid",
                ownerId));
    }

    @Test
    void directMessage_everyoneReachesOnlyItsMembers() throws Exception {
        // Arrange
        String channelId = openDirect(member, adminId);

        // Act
        send(member, channelId, "Heads up <@everyone>");

        // Assert: the owner of the organization is not in the conversation and has no count for it.
        mockMvc.perform(in(tenant, get("/kazan/chat/unread"), owner, null))
                .andExpect(jsonPath("$.data.channels[*].id", not(hasItem(channelId))));
        mockMvc.perform(in(tenant, get("/kazan/chat/unread"), admin, null))
                .andExpect(jsonPath("$.data.channels[?(@.id == '" + channelId + "')].mentionCount")
                        .value(hasItem(1)));
    }

    @Test
    void searchDirect_findsOnlyTheReadersOwnConversations() throws Exception {
        // Arrange
        String mine = openDirect(member, adminId);
        String theirs = openDirect(owner, adminId);
        send(member, mine, "zebra crossing at noon");
        send(owner, theirs, "zebra stripes on the wall");

        // Act & Assert: the member finds their own message, not the owner's with the admin.
        mockMvc.perform(in(tenant, get("/kazan/chat/search").param("q", "zebra").param("direct", "true"),
                        member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].channelId").value(mine));
        // The channel search never reaches into direct conversations.
        mockMvc.perform(in(tenant, get("/kazan/chat/search").param("q", "zebra"), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(0)));
    }

    @Test
    void ownerOrAdminInADirectConversation_cannotDeleteOrPinAnotherMembersMessage() throws Exception {
        // Arrange: the organization's admin in a direct message, its owner in a group
        String direct = openDirect(admin, memberId);
        String inDirect = send(member, direct, "only I decide on this one");
        String group = createGroup(owner, "Owners too", memberId, extra.getUser().getId().toString());
        String inGroup = send(member, group, "nor on this one");

        // Act & Assert: neither the admin nor the owner deletes or pins the member's messages
        mockMvc.perform(in(tenant, delete("/kazan/chat/messages/" + inDirect), admin, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_007"));
        mockMvc.perform(in(tenant, put("/kazan/chat/messages/" + inDirect + "/pin"), admin, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_006"));
        mockMvc.perform(in(tenant, delete("/kazan/chat/messages/" + inGroup), owner, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_007"));
        mockMvc.perform(in(tenant, put("/kazan/chat/messages/" + inGroup + "/pin"), owner, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_006"));
        // The author still does both.
        mockMvc.perform(in(tenant, put("/kazan/chat/messages/" + inDirect + "/pin"), member, null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, delete("/kazan/chat/messages/" + inGroup), member, null))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void directMessage_hasNoThreadsAndCannotBeLeft() throws Exception {
        // Arrange
        String channelId = openDirect(member, adminId);
        String messageId = send(member, channelId, "Start a thread?");

        // Act and assert
        mockMvc.perform(in(tenant, post("/kazan/chat/threads"), member,
                        "{\"rootMessageId\":\"" + messageId + "\",\"title\":\"Nope\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_065"));
        mockMvc.perform(in(tenant, delete("/kazan/chat/direct/" + channelId + "/membership"), member, null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_065"));
    }

    // ── Group chats ──────────────────────────────────────────────────────────

    @Test
    void createGroup_recordsItsCreationWithoutCountingItAsUnread() throws Exception {
        // Act
        String groupId = createGroup(owner, "Release crew", adminId, memberId);

        // Assert
        mockMvc.perform(in(tenant, get("/kazan/chat/direct/" + groupId), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("GROUP"))
                .andExpect(jsonPath("$.data.name").value("Release crew"))
                .andExpect(jsonPath("$.data.ownerId").value(ownerId))
                .andExpect(jsonPath("$.data.memberIds", hasSize(3)))
                .andExpect(jsonPath("$.data.lastMessage.systemEvent").value("GROUP_CREATED"))
                .andExpect(jsonPath("$.data.lastMessage.systemUserIds", hasItem(adminId)));
        mockMvc.perform(in(tenant, get("/kazan/chat/unread"), admin, null))
                .andExpect(jsonPath("$.data.channels[?(@.id == '" + groupId + "')].unread").value(hasItem(0)));
    }

    @Test
    void createGroup_withOneOtherPerson_answers422() throws Exception {
        mockMvc.perform(in(tenant, post("/kazan/chat/direct/groups"), owner,
                        "{\"name\":\"Pair\",\"userIds\":[\"" + adminId + "\"]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_064"));
    }

    @Test
    void groupChanges_areTheOwnersAlone() throws Exception {
        // Arrange
        String groupId = createGroup(owner, "Crew", adminId, memberId);

        // Act and assert
        mockMvc.perform(in(tenant, put("/kazan/chat/direct/" + groupId), member, "{\"name\":\"Mine now\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("KAZ_SEC_014"));
        mockMvc.perform(in(tenant, delete("/kazan/chat/direct/" + groupId + "/members/" + adminId), member, null))
                .andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, delete("/kazan/chat/direct/" + groupId), member, null))
                .andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, put("/kazan/chat/direct/" + groupId), owner, "{\"name\":\"Release crew\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Release crew"))
                .andExpect(jsonPath("$.data.lastMessage.systemEvent").value("GROUP_RENAMED"));
    }

    @Test
    void removedMember_losesTheGroupAndItsHistory() throws Exception {
        // Arrange
        String extraId = extra.getUser().getId().toString();
        String groupId = createGroup(owner, "Crew", adminId, memberId);
        mockMvc.perform(in(tenant, put("/kazan/chat/direct/" + groupId + "/members"), owner,
                        "{\"userIds\":[\"" + extraId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberIds", hasSize(4)))
                .andExpect(jsonPath("$.data.lastMessage.systemEvent").value("MEMBERS_ADDED"));
        RequestPostProcessor extraJwt = jwtOf(extra.getUser());
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", groupId), extraJwt, null))
                .andExpect(status().isOk());

        // Act
        mockMvc.perform(in(tenant, delete("/kazan/chat/direct/" + groupId + "/members/" + extraId), owner, null))
                .andExpect(status().isOk());

        // Assert
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", groupId), extraJwt, null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, get("/kazan/chat/direct"), extraJwt, null))
                .andExpect(jsonPath("$.data[*].id", not(hasItem(groupId))));
        mockMvc.perform(in(tenant, get("/kazan/chat/direct/" + groupId), owner, null))
                .andExpect(jsonPath("$.data.memberIds", hasSize(3)))
                .andExpect(jsonPath("$.data.lastMessage.systemEvent").value("MEMBER_REMOVED"));
    }

    @Test
    void ownerWhoLeaves_handsTheGroupToTheLongestStandingMember() throws Exception {
        // Arrange
        String groupId = createGroup(owner, "Crew", adminId, memberId);
        // The two joined with the group, at the same instant; the user ID orders them, as in PostgreSQL.
        String heir = List.of(adminId, memberId).stream().sorted().findFirst().orElseThrow();

        // Act
        mockMvc.perform(in(tenant, delete("/kazan/chat/direct/" + groupId + "/membership"), owner, null))
                .andExpect(status().isOk());

        // Assert
        mockMvc.perform(in(tenant, get("/kazan/chat/direct/" + groupId), admin, null))
                .andExpect(jsonPath("$.data.ownerId").value(heir))
                .andExpect(jsonPath("$.data.memberIds", not(hasItem(ownerId))))
                .andExpect(jsonPath("$.data.lastMessage.systemEvent").value("OWNER_CHANGED"));
        mockMvc.perform(in(tenant, get("/kazan/chat/messages").param("channelId", groupId), owner, null))
                .andExpect(status().isNotFound());
    }

    @Test
    void lastMemberWhoLeaves_deletesTheGroup() throws Exception {
        // Arrange
        String groupId = createGroup(owner, "Crew", adminId, memberId);
        mockMvc.perform(in(tenant, delete("/kazan/chat/direct/" + groupId + "/membership"), owner, null));
        mockMvc.perform(in(tenant, delete("/kazan/chat/direct/" + groupId + "/membership"), admin, null));

        // Act
        mockMvc.perform(in(tenant, delete("/kazan/chat/direct/" + groupId + "/membership"), member, null))
                .andExpect(status().isOk());

        // Assert
        assertEquals(1L, count("SELECT count(*) FROM kazan.chat_channels WHERE id = ?::uuid AND deleted = TRUE",
                groupId));
    }

    @Test
    void systemMessage_cannotBeEditedOrReactedTo() throws Exception {
        // Arrange
        String groupId = createGroup(owner, "Crew", adminId, memberId);
        String systemMessageId = read(mockMvc.perform(in(tenant, get("/kazan/chat/direct/" + groupId), owner, null))
                .andReturn(), "$.data.lastMessage.id");

        // Act and assert
        mockMvc.perform(in(tenant, put("/kazan/chat/messages/" + systemMessageId), owner, "{\"content\":\"edited\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_066"));
        mockMvc.perform(in(tenant, post("/kazan/chat/messages/" + systemMessageId + "/reactions"), owner,
                        "{\"emoji\":\"👍\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_066"));
    }

    // ── Forwarding ───────────────────────────────────────────────────────────

    @Test
    void forward_writesMentionsAsPlainNamesAndTellsTheOriginalAuthorNothing() throws Exception {
        // Arrange
        String channelId = read(mockMvc.perform(in(tenant, post("/kazan/chat/channels"), owner,
                        "{\"name\":\"general" + uniqueSuffix() + "\",\"visibility\":\"PUBLIC\",\"purpose\":\"GENERAL\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        String sourceId = send(owner, channelId, "Ship it <@" + adminId + ">");
        String directId = openDirect(member, adminId);

        // Act
        mockMvc.perform(in(tenant, post("/kazan/chat/messages/" + sourceId + "/forward"), member,
                        "{\"channelIds\":[\"" + directId + "\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].forwarded").value(true))
                .andExpect(jsonPath("$.data[0].channelId").value(directId))
                .andExpect(jsonPath("$.data[0].author.userId").value(memberId))
                .andExpect(jsonPath("$.data[0].content", startsWith("Ship it @")))
                .andExpect(jsonPath("$.data[0].content", not(containsString("<@"))))
                .andExpect(jsonPath("$.data[0].mentionedUserIds", empty()));

        // Assert: the copy names neither the source nor its author.
        assertEquals(0L, count("SELECT count(*) FROM kazan.chat_message_mentions mm "
                + "JOIN kazan.chat_messages m ON m.id = mm.message_id WHERE m.channel_id = ?::uuid", directId));
    }

    @Test
    void forward_toAConversationTheCallerCannotRead_storesNothing() throws Exception {
        // Arrange
        String directId = openDirect(member, adminId);
        String sourceId = send(member, directId, "Secret");
        String othersDirect = openDirect(owner, adminId);

        // Act and assert
        mockMvc.perform(in(tenant, post("/kazan/chat/messages/" + sourceId + "/forward"), member,
                        "{\"channelIds\":[\"" + othersDirect + "\"]}"))
                .andExpect(status().isNotFound());
        assertEquals(0L, count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ?::uuid",
                othersDirect));
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private String openDirect(RequestPostProcessor caller, String userId) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/chat/direct"), caller, "{\"userId\":\"" + userId + "\"}"))
                .andExpect(status().isOk())
                .andReturn(), "$.data.id");
    }

    private String createGroup(RequestPostProcessor caller, String name, String... userIds) throws Exception {
        String ids = String.join("\",\"", userIds);
        ResultActions created = mockMvc.perform(in(tenant, post("/kazan/chat/direct/groups"), caller,
                "{\"name\":\"" + name + "\",\"userIds\":[\"" + ids + "\"]}"));
        return read(created.andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String send(RequestPostProcessor caller, String channelId, String content) throws Exception {
        MockMultipartFile message = new MockMultipartFile("message", "", MediaType.APPLICATION_JSON_VALUE,
                ("{\"content\":\"" + content + "\",\"channelId\":\"" + channelId
                        + "\",\"clientNonce\":\"" + UUID.randomUUID() + "\"}").getBytes());
        return read(mockMvc.perform(multipart("/kazan/chat/messages").file(message)
                        .with(caller).header("X-Organization-ID", tenant.id()))
                .andExpect(status().is2xxSuccessful())
                .andReturn(), "$.data.id");
    }

    private static org.hamcrest.Matcher<String> startsWith(String prefix) {
        return org.hamcrest.Matchers.startsWith(prefix);
    }
}
