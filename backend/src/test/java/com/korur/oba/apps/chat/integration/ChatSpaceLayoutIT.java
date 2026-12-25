package com.korur.oba.apps.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the shared order of chat spaces and the shared channel layout of one space over HTTP: an admin
 * reorders groups and channels, moving a channel into a group; a layout or space order that misses a live
 * item, names one that is gone or names one twice answers 409 KAZ_STA_048 and moves nothing; one that names
 * an item with an outdated version answers 409 KAZ_STA_049, while one built from the versions the last save
 * answered passes, and a layout save leaves the space's own version alone; GET
 * /chat/channels lists a space's ungrouped channels first, then its groups in order, each by channel
 * position. An unknown space answers 404, a body without its lists 422, and a member may neither arrange
 * a space nor order the spaces.
 *
 * Bigger picture:
 * Every member of a space sees the same channel column, so the layout an admin saves must be complete
 * and current, and the channel list must come back in exactly that order.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-25
 */
@DisplayName("Chat space layout and order")
class ChatSpaceLayoutIT extends AbstractTenantIT {

    private Tenant tenant;
    private UUID organizationId;
    private UUID spaceId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        spaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, ?, ?, ?)",
                spaceId, "Engineering", 5, organizationId);
    }

    // Another live space of the organization stored directly, at the given position. The test organization
    // starts with only the space of setUp, because the event that creates a default space is not published.
    private UUID insertSpace(String name, int position) {
        UUID otherSpaceId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, ?, ?, ?)",
                otherSpaceId, name, position, organizationId);
        return otherSpaceId;
    }

    // A live group of the space stored directly, at the given position.
    private UUID insertGroup(String name, int position) {
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_space_groups (id, name, position, space_id, organization_id) "
                + "VALUES (?, ?, ?, ?, ?)", groupId, name, position, spaceId, organizationId);
        return groupId;
    }

    // A live general channel of the space stored directly, in the given group or none, at the given position.
    private UUID insertChannel(String name, UUID spaceGroupId, int position) {
        UUID channelId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id, space_id, space_group_id, position) "
                + "VALUES (?, ?, ?, 'TEXT', 'GENERAL', 'PUBLIC', ?, ?, ?, ?)",
                channelId, name, name + "-" + uniqueSuffix().substring(0, 8), organizationId, spaceId,
                spaceGroupId, position);
        return channelId;
    }

    // The channels written as layout entries at the stored version 0, for a request body.
    private static String channelEntries(List<UUID> channels) {
        List<String> entries = new ArrayList<>();
        // Every channel is written with its ID and version.
        for (UUID id : channels) {
            entries.add("{\"channelId\":\"" + id + "\",\"version\":0}");
        }
        return "[" + String.join(",", entries) + "]";
    }

    // The spaces written as order entries at the stored version 0, for a request body.
    private static String spaceOrder(List<UUID> spaces) {
        List<String> entries = new ArrayList<>();
        // Every space is written with its ID and version.
        for (UUID id : spaces) {
            entries.add("{\"spaceId\":\"" + id + "\",\"version\":0}");
        }
        return "{\"spaces\":[" + String.join(",", entries) + "]}";
    }

    // A group entry of a layout at the given version with the given channels at version 0.
    private static String groupEntry(UUID groupId, long version, List<UUID> channels) {
        return "{\"spaceGroupId\":\"" + groupId + "\",\"version\":" + version + ",\"channels\":"
                + channelEntries(channels) + "}";
    }

    // The stored version of a row of the given chat table.
    private long storedVersion(String table, UUID id) {
        return jdbcTemplate.queryForObject("SELECT version FROM kazan." + table + " WHERE id = ?", Long.class, id);
    }

    // The admin saves a layout of the space that answers 409 KAZ_STA_048 as stale.
    private void expectStaleLayout(String body) throws Exception {
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_048"));
    }

    // The organization's live spaces in their stored order.
    private List<UUID> selectLiveSpacesInOrder() {
        return jdbcTemplate.queryForList("SELECT id FROM kazan.chat_spaces WHERE organization_id = ? "
                + "AND deleted = false ORDER BY position, id", UUID.class, organizationId);
    }

    @Test
    @DisplayName("An admin's layout swaps the groups and is answered with the space in the new order")
    void currentLayout_answersTheSpaceInItsNewOrder() throws Exception {
        // Arrange: two groups, and a layout that puts sales above design.
        UUID design = insertGroup("Design", 0);
        UUID sales = insertGroup("Sales", 1);
        String body = "{\"channels\":[],\"groups\":[" + groupEntry(sales, 0, List.of()) + ","
                + groupEntry(design, 0, List.of()) + "]}";

        // Act and Assert: the admin saves the layout and gets the space with sales above design.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.space.groups[*].name").value(contains("Sales", "Design")));
    }

    @Test
    @DisplayName("A channel the layout lists under another group moves into it")
    void currentLayout_movesTheChannelIntoItsGroup() throws Exception {
        // Arrange: an ungrouped channel, and a layout that lists it under the sales group.
        UUID sales = insertGroup("Sales", 0);
        UUID general = insertChannel("general", null, 0);
        String body = "{\"channels\":[],\"groups\":[" + groupEntry(sales, 0, List.of(general)) + "]}";

        // Act: the admin saves the layout.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isOk());

        // Assert: general now sits in sales.
        UUID generalGroup = jdbcTemplate.queryForObject("SELECT space_group_id FROM kazan.chat_channels WHERE id = ?",
                UUID.class, general);
        assertThat(generalGroup).isEqualTo(sales);
    }

    @Test
    @DisplayName("The channel list follows the saved layout: ungrouped first, then each group in order")
    void currentLayout_ordersTheChannelList() throws Exception {
        // Arrange: two groups, two ungrouped channels and one channel in each group; the layout swaps the
        // groups and moves general into sales behind leads.
        UUID design = insertGroup("Design", 0);
        UUID sales = insertGroup("Sales", 1);
        UUID general = insertChannel("general", null, 0);
        UUID random = insertChannel("random", null, 1);
        UUID mockups = insertChannel("mockups", design, 0);
        UUID leads = insertChannel("leads", sales, 0);
        String body = "{\"channels\":" + channelEntries(List.of(random)) + ",\"groups\":["
                + groupEntry(sales, 0, List.of(leads, general)) + "," + groupEntry(design, 0, List.of(mockups)) + "]}";
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isOk());

        // Act and Assert: the channel list shows the space's channels in the new layout.
        mockMvc.perform(in(tenant, get("/chat/channels"), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.spaceId == '" + spaceId + "')].id").value(contains(
                        random.toString(), leads.toString(), general.toString(), mockups.toString())));
    }

    @Test
    @DisplayName("A layout that misses a channel added meanwhile answers 409 and moves nothing")
    void staleLayout_isRefused() throws Exception {
        // Arrange: a channel was added after the admin loaded the layout.
        UUID general = insertChannel("general", null, 0);
        UUID added = insertChannel("added", null, 1);

        // Act: the admin saves a layout that names only general, and it answers 409.
        expectStaleLayout("{\"channels\":" + channelEntries(List.of(general)) + ",\"groups\":[]}");

        // Assert: the added channel keeps its place.
        Integer addedPosition = jdbcTemplate.queryForObject("SELECT position FROM kazan.chat_channels WHERE id = ?",
                Integer.class, added);
        assertThat(addedPosition).isEqualTo(1);
    }

    @Test
    @DisplayName("A layout that names a channel twice answers 409")
    void repeatedChannel_isRefused() throws Exception {
        // Arrange: the space has one channel.
        UUID general = insertChannel("general", null, 0);

        // Act and Assert: naming it twice is refused as stale.
        expectStaleLayout("{\"channels\":" + channelEntries(List.of(general, general)) + ",\"groups\":[]}");
    }

    @Test
    @DisplayName("A layout that names a channel the space does not have answers 409")
    void removedChannel_isRefused() throws Exception {
        // Arrange: the space has one channel.
        UUID general = insertChannel("general", null, 0);

        // Act and Assert: naming a channel that is gone as well is refused as stale.
        expectStaleLayout("{\"channels\":" + channelEntries(List.of(general, UUID.randomUUID()))
                + ",\"groups\":[]}");
    }

    @Test
    @DisplayName("A layout that misses a group added meanwhile answers 409 and moves no group")
    void staleGroups_areRefused() throws Exception {
        // Arrange: two groups, the second one added after the admin loaded the layout.
        UUID design = insertGroup("Design", 0);
        UUID sales = insertGroup("Sales", 1);

        // Act: the admin saves a layout that names only design, and it answers 409.
        expectStaleLayout("{\"channels\":[],\"groups\":[" + groupEntry(design, 0, List.of()) + "]}");

        // Assert: the added group keeps its place.
        Integer salesPosition = jdbcTemplate.queryForObject("SELECT position FROM kazan.chat_space_groups WHERE id = ?",
                Integer.class, sales);
        assertThat(salesPosition).isEqualTo(1);
    }

    @Test
    @DisplayName("A space the organization does not have answers 404")
    void unknownSpace_isNotFound() throws Exception {
        // Act and Assert: a space ID the organization does not have is not found.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + UUID.randomUUID() + "/layout"),
                        jwtOf(tenant.admin().getUser()), "{\"channels\":[],\"groups\":[]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_034"));
    }

    @Test
    @DisplayName("A layout without its group list answers 422")
    void layoutWithoutGroups_isInvalid() throws Exception {
        // Act and Assert: a layout without its group list is invalid.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        "{\"channels\":[]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("An admin's space order is stored")
    void spaceOrder_isStored() throws Exception {
        // Arrange: a second space behind engineering, and the organization's live spaces the other way round.
        UUID sales = insertSpace("Sales", 6);
        List<UUID> reversed = new ArrayList<>(selectLiveSpacesInOrder());
        Collections.reverse(reversed);

        // Act: the admin saves the reversed order.
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.admin().getUser()),
                        spaceOrder(reversed)))
                .andExpect(status().isOk());

        // Assert: the spaces are stored in the new order, sales above engineering.
        assertThat(selectLiveSpacesInOrder()).containsExactly(sales, spaceId);
    }

    @Test
    @DisplayName("A space order missing a space added meanwhile answers 409 and moves nothing")
    void staleSpaceOrder_isRefused() throws Exception {
        // Arrange: a second space was added after the admin loaded the order.
        UUID sales = insertSpace("Sales", 6);

        // Act: an order naming only engineering is refused as stale.
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.admin().getUser()),
                        spaceOrder(List.of(spaceId))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_048"));

        // Assert: both spaces keep their places.
        assertThat(selectLiveSpacesInOrder()).containsExactly(spaceId, sales);
    }

    @Test
    @DisplayName("A member may not arrange a space")
    void member_mayNotArrangeASpace() throws Exception {
        // Act and Assert: a member saving a layout is refused.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.member().getUser()),
                        "{\"channels\":[],\"groups\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    @Test
    @DisplayName("A member may not order the spaces")
    void member_mayNotOrderTheSpaces() throws Exception {
        // Act and Assert: a member saving the space order is refused.
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.member().getUser()),
                        spaceOrder(List.of(spaceId))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    @Test
    @DisplayName("A layout naming a channel with an outdated version answers 409 and moves nothing")
    void outdatedChannelVersion_isRefused() throws Exception {
        // Arrange: general was changed after the admin loaded the layout, so it is at version 1 now.
        UUID sales = insertGroup("Sales", 0);
        UUID general = insertChannel("general", null, 0);
        jdbcTemplate.update("UPDATE kazan.chat_channels SET version = 1 WHERE id = ?", general);
        String body = "{\"channels\":[],\"groups\":[" + groupEntry(sales, 0, List.of(general)) + "]}";

        // Act: the admin saves a layout naming general at version 0, and it answers 409 KAZ_STA_049.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_049"));

        // Assert: general stays ungrouped.
        UUID generalGroup = jdbcTemplate.queryForObject("SELECT space_group_id FROM kazan.chat_channels WHERE id = ?",
                UUID.class, general);
        assertThat(generalGroup).isNull();
    }

    @Test
    @DisplayName("A layout naming a group with an outdated version answers 409 and moves no group")
    void outdatedGroupVersion_isRefused() throws Exception {
        // Arrange: design was renamed after the admin loaded the layout, so it is at version 1 now.
        UUID design = insertGroup("Design", 0);
        UUID sales = insertGroup("Sales", 1);
        jdbcTemplate.update("UPDATE kazan.chat_space_groups SET version = 1 WHERE id = ?", design);
        String body = "{\"channels\":[],\"groups\":[" + groupEntry(sales, 0, List.of()) + ","
                + groupEntry(design, 0, List.of()) + "]}";

        // Act: the admin saves a layout naming design at version 0, and it answers 409 KAZ_STA_049.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_049"));

        // Assert: sales keeps its place below design.
        Integer salesPosition = jdbcTemplate.queryForObject("SELECT position FROM kazan.chat_space_groups WHERE id = ?",
                Integer.class, sales);
        assertThat(salesPosition).isEqualTo(1);
    }

    @Test
    @DisplayName("A second layout saved with the versions the first one answered passes")
    void secondLayout_withTheReturnedVersions_passes() throws Exception {
        // Arrange: two groups and a channel in design; the first layout moves the channel into sales and swaps
        // the groups.
        UUID design = insertGroup("Design", 0);
        UUID sales = insertGroup("Sales", 1);
        UUID mockups = insertChannel("mockups", design, 0);
        String first = "{\"channels\":[],\"groups\":[" + groupEntry(sales, 0, List.of(mockups)) + ","
                + groupEntry(design, 0, List.of()) + "]}";
        String answer = mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"),
                        jwtOf(tenant.admin().getUser()), first))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long channelVersion = ((Number) JsonPath.read(answer, "$.data.channels[0].version")).longValue();
        long salesVersion = ((Number) JsonPath.read(answer, "$.data.space.groups[0].version")).longValue();
        long designVersion = ((Number) JsonPath.read(answer, "$.data.space.groups[1].version")).longValue();
        String second = "{\"channels\":[{\"channelId\":\"" + mockups + "\",\"version\":" + channelVersion
                + "}],\"groups\":[" + groupEntry(design, designVersion, List.of()) + ","
                + groupEntry(sales, salesVersion, List.of()) + "]}";

        // Act and Assert: the second layout, built from the answer, is saved; the moved channel and both
        // groups were raised by the first one.
        assertThat(List.of(channelVersion, salesVersion, designVersion)).containsExactly(1L, 1L, 1L);
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.space.groups[*].name").value(contains("Design", "Sales")));
    }

    @Test
    @DisplayName("A layout save leaves the space's own version unchanged")
    void layout_leavesTheSpaceVersionUnchanged() throws Exception {
        // Arrange: a group, and a layout that names it.
        UUID sales = insertGroup("Sales", 0);
        String body = "{\"channels\":[],\"groups\":[" + groupEntry(sales, 0, List.of()) + "]}";

        // Act: the admin saves the layout.
        mockMvc.perform(in(tenant, put("/chat/spaces/" + spaceId + "/layout"), jwtOf(tenant.admin().getUser()),
                        body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.space.version").value(0));

        // Assert: the stored space is still at version 0, so a rename from the old copy still passes.
        assertThat(storedVersion("chat_spaces", spaceId)).isZero();
    }

    @Test
    @DisplayName("A space order naming a space with an outdated version answers 409 and moves nothing")
    void outdatedSpaceVersion_isRefused() throws Exception {
        // Arrange: the organization's spaces the other way round, one of them renamed after the admin loaded them.
        List<UUID> liveSpaces = selectLiveSpacesInOrder();
        List<UUID> reversed = new ArrayList<>(liveSpaces);
        Collections.reverse(reversed);
        jdbcTemplate.update("UPDATE kazan.chat_spaces SET version = 1 WHERE id = ?", spaceId);

        // Act: the admin saves the order naming every space at version 0, and it answers 409 KAZ_STA_049.
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.admin().getUser()),
                        spaceOrder(reversed)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_049"));

        // Assert: the spaces keep their order.
        assertThat(selectLiveSpacesInOrder()).containsExactlyElementsOf(liveSpaces);
    }

    @Test
    @DisplayName("A second space order saved with the versions the first one answered passes")
    void secondOrder_withTheReturnedVersions_passes() throws Exception {
        // Arrange: the organization's spaces the other way round, saved once.
        List<UUID> liveSpaces = selectLiveSpacesInOrder();
        List<UUID> reversed = new ArrayList<>(liveSpaces);
        Collections.reverse(reversed);
        String answer = mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.admin().getUser()),
                        spaceOrder(reversed)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(answer, "$.data[*].id");
        List<Number> versions = JsonPath.read(answer, "$.data[*].version");
        List<String> entries = new ArrayList<>();
        // The second order puts the spaces back, each with the version the first answer gave it.
        for (int index = ids.size() - 1; index >= 0; index--) {
            entries.add("{\"spaceId\":\"" + ids.get(index) + "\",\"version\":" + versions.get(index) + "}");
        }

        // Act: the admin saves the original order with the returned versions.
        mockMvc.perform(in(tenant, put("/chat/spaces/order"), jwtOf(tenant.admin().getUser()),
                        "{\"spaces\":[" + String.join(",", entries) + "]}"))
                .andExpect(status().isOk());

        // Assert: the spaces are back in their original order.
        assertThat(selectLiveSpacesInOrder()).containsExactlyElementsOf(liveSpaces);
    }
}
