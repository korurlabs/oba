package com.korur.oba.apps.kazan.chat.integration;

// 1. Framework-level
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Listing who is in each voice channel against the real schema and the whole request chain: a private
 * channel's participants reach only the users on its member list (an organization ADMIN off the list included),
 * a public channel's reach every member, rows of another organization never appear, and the number of SQL
 * statements does not grow with the number of participants.
 */
class ChatVoiceParticipantsIT extends AbstractTenantIT {

    private static final String PARTICIPANTS_PATH = "/kazan/chat/voice/participants";

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Tenant tenant;
    private RequestPostProcessor owner;
    private RequestPostProcessor admin;
    private RequestPostProcessor member;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        owner = jwtOf(tenant.owner().getUser());
        admin = jwtOf(tenant.admin().getUser());
        member = jwtOf(tenant.member().getUser());
    }

    @Test
    @DisplayName("A private voice channel's participants are hidden from a member and an admin who are not on its list")
    void listParticipants_hidesPrivateChannelsFromUsersOffTheList() throws Exception {
        // Arrange: the owner creates a public and a private channel; the private list holds the owner only.
        String publicChannelId = createChannel("{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");
        String privateChannelId = createChannel("{\"name\":\"Board\",\"visibility\":\"PRIVATE\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");
        insertParticipant(publicChannelId, tenant.owner().getUser().getId(), "PA_public");
        insertParticipant(privateChannelId, tenant.owner().getUser().getId(), "PA_private");

        // Act and Assert: the off-list member and the off-list admin see only the public channel.
        assertOnlyChannel(member, publicChannelId);
        assertOnlyChannel(admin, publicChannelId);

        // Act and Assert: the owner, on the list, sees both.
        mockMvc.perform(in(tenant, get(PARTICIPANTS_PATH), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].channelId", containsInAnyOrder(publicChannelId, privateChannelId)));
    }

    @Test
    @DisplayName("A private voice channel's participants are shown to a member who is on its list")
    void listParticipants_showsPrivateChannelToListedMember() throws Exception {
        // Arrange
        String privateChannelId = createChannel("{\"name\":\"Board\",\"visibility\":\"PRIVATE\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\",\"memberIds\":[\""
                + tenant.member().getUser().getId() + "\"]}");
        insertParticipant(privateChannelId, tenant.owner().getUser().getId(), "PA_private");

        // Act and Assert
        assertOnlyChannel(member, privateChannelId);
        mockMvc.perform(in(tenant, get(PARTICIPANTS_PATH), admin, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    @DisplayName("Participants of another organization's voice channel are never returned")
    void listParticipants_otherOrganization_neverReturned() throws Exception {
        // Arrange: another organization has a public channel with a participant.
        Tenant other = newTenant();
        String otherChannelId = read(mockMvc.perform(in(other, post("/kazan/chat/channels"),
                        jwtOf(other.owner().getUser()), "{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\","
                        + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        insertParticipant(other, otherChannelId, other.owner().getUser().getId(), "PA_other");
        String ownChannelId = createChannel("{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");
        insertParticipant(ownChannelId, tenant.owner().getUser().getId(), "PA_own");

        // Act and Assert
        assertOnlyChannel(member, ownChannelId);
    }

    @Test
    @DisplayName("Listing 2 and 5 participants runs the same number of SQL statements")
    void listParticipants_statementCountDoesNotGrowWithParticipants() throws Exception {
        // Arrange
        String channelId = createChannel("{\"name\":\"Lounge\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}");
        insertParticipant(channelId, tenant.owner().getUser().getId(), "PA_1");
        insertParticipant(channelId, tenant.admin().getUser().getId(), "PA_2");
        // The first call warms the plan caches and the connection pool, as a running server has.
        countStatementsOfListing(2);
        long statementsForTwo = countStatementsOfListing(2);
        insertParticipant(channelId, tenant.member().getUser().getId(), "PA_3");
        insertParticipant(channelId, signIn(tenant, "extra1").user().getId(), "PA_4");
        insertParticipant(channelId, signIn(tenant, "extra2").user().getId(), "PA_5");

        // Act
        long statementsForFive = countStatementsOfListing(5);

        // Assert
        assertThat(statementsForFive).as("statements for 5 vs 2 participants").isEqualTo(statementsForTwo);
    }

    private void assertOnlyChannel(RequestPostProcessor caller, String channelId) throws Exception {
        mockMvc.perform(in(tenant, get(PARTICIPANTS_PATH), caller, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].channelId").value(channelId));
    }

    private long countStatementsOfListing(int expectedParticipants) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean statisticsWereEnabled = statistics.isStatisticsEnabled();
        try {
            // Statistics are on for the listing only, so the setup statements are not counted.
            statistics.setStatisticsEnabled(true);
            statistics.clear();
            mockMvc.perform(in(tenant, get(PARTICIPANTS_PATH), member, null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].participants", hasSize(expectedParticipants)));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(statisticsWereEnabled);
        }
    }

    private String createChannel(String body) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/chat/channels"), owner, body))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.id");
    }

    private void insertParticipant(String channelId, UUID userId, String participantSid) {
        insertParticipant(tenant, channelId, userId, participantSid);
    }

    private void insertParticipant(Tenant of, String channelId, UUID userId, String participantSid) {
        jdbcTemplate.update("""
                INSERT INTO kazan.chat_voice_participants
                    (id, channel_id, organization_id, user_id, participant_sid, joined_at)
                VALUES (gen_random_uuid(), ?::uuid, ?, ?, ?, now())
                """, channelId, of.organization().getId(), userId, participantSid);
    }
}
