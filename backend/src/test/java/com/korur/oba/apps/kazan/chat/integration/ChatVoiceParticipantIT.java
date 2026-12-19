package com.korur.oba.apps.kazan.chat.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.repository.ChatVoiceParticipantRepository;
import com.korur.oba.support.AbstractTenantIT;

/**
 * The native participant writes of voice channels against real Postgres: the upsert on the
 * (channel, user) constraint, the delete that only removes the session it names, and the clearing of
 * one channel's room.
 */
class ChatVoiceParticipantIT extends AbstractTenantIT {

    @Autowired
    private ChatVoiceParticipantRepository repository;
    @Autowired
    private TransactionTemplate transactionTemplate;

    private Tenant tenant;
    private UUID organizationId;
    private UUID userId;
    private UUID channelId;
    private RequestPostProcessor admin;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        admin = jwtOf(tenant.admin().getUser());
        organizationId = tenant.organization().getId();
        userId = tenant.member().getUser().getId();
        channelId = UUID.fromString(createVoiceChannel("Lounge"));
    }

    @Test
    @DisplayName("A join inserts one row with the session and join time")
    void upsertParticipant_firstJoin_insertsRow() throws Exception {
        // Arrange
        Instant joinedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);

        // Act
        int written = upsert(channelId, userId, "PA_one", joinedAt);

        // Assert
        assertThat(written).isEqualTo(1);
        assertThat(rows(channelId)).isEqualTo(1);
        assertThat(sidOf(channelId, userId)).isEqualTo("PA_one");
        assertThat(joinedAtOf(channelId, userId)).isEqualTo(joinedAt);
    }

    @Test
    @DisplayName("A second join of the same user replaces the session and join time in the same row")
    void upsertParticipant_secondJoin_replacesSessionAndJoinTime() throws Exception {
        // Arrange
        Instant first = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
        Instant second = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        upsert(channelId, userId, "PA_old", first);

        // Act
        int written = upsert(channelId, userId, "PA_new", second);

        // Assert
        assertThat(written).isEqualTo(1);
        assertThat(rows(channelId)).isEqualTo(1);
        assertThat(sidOf(channelId, userId)).isEqualTo("PA_new");
        assertThat(joinedAtOf(channelId, userId)).isEqualTo(second);
    }

    @Test
    @DisplayName("A leave with a stale session leaves the row of the current session")
    void deleteByChannelIdAndParticipantSid_staleSession_keepsRow() throws Exception {
        // Arrange
        upsert(channelId, userId, "PA_new", Instant.now());

        // Act
        int removed = inTransaction(() -> repository.deleteByChannelIdAndParticipantSid(channelId, "PA_old"));

        // Assert
        assertThat(removed).isZero();
        assertThat(sidOf(channelId, userId)).isEqualTo("PA_new");
    }

    @Test
    @DisplayName("A leave with the current session deletes the row")
    void deleteByChannelIdAndParticipantSid_currentSession_deletesRow() throws Exception {
        // Arrange
        upsert(channelId, userId, "PA_new", Instant.now());

        // Act
        int removed = inTransaction(() -> repository.deleteByChannelIdAndParticipantSid(channelId, "PA_new"));

        // Assert
        assertThat(removed).isEqualTo(1);
        assertThat(rows(channelId)).isZero();
    }

    @Test
    @DisplayName("Clearing a room deletes every participant of that channel and no other channel's")
    void deleteAllByChannelId_clearsOnlyThatChannel() throws Exception {
        // Arrange
        UUID otherChannelId = UUID.fromString(createVoiceChannel("Other"));
        UUID adminId = tenant.admin().getUser().getId();
        upsert(channelId, userId, "PA_a", Instant.now());
        upsert(channelId, adminId, "PA_b", Instant.now());
        upsert(otherChannelId, userId, "PA_c", Instant.now());

        // Act
        int removed = inTransaction(() -> repository.deleteAllByChannelId(channelId));

        // Assert
        assertThat(removed).isEqualTo(2);
        assertThat(rows(channelId)).isZero();
        assertThat(rows(otherChannelId)).isEqualTo(1);
    }

    @Test
    @DisplayName("Removing a user from a channel deletes only that user's row in that channel")
    void deleteByChannelIdAndUserId_deletesOnlyThatUsersRowInThatChannel() throws Exception {
        // Arrange
        UUID otherChannelId = UUID.fromString(createVoiceChannel("Other"));
        UUID adminId = tenant.admin().getUser().getId();
        upsert(channelId, userId, "PA_a", Instant.now());
        upsert(channelId, adminId, "PA_b", Instant.now());
        upsert(otherChannelId, userId, "PA_c", Instant.now());

        // Act
        int removed = inTransaction(() -> repository.deleteByChannelIdAndUserId(channelId, userId));

        // Assert
        assertThat(removed).isEqualTo(1);
        assertThat(rows(channelId)).isEqualTo(1);
        assertThat(sidOf(channelId, adminId)).isEqualTo("PA_b");
        assertThat(sidOf(otherChannelId, userId)).isEqualTo("PA_c");
    }

    @Test
    @DisplayName("Removing a user with no row in the channel deletes nothing")
    void deleteByChannelIdAndUserId_noRow_deletesNothing() throws Exception {
        // Arrange
        upsert(channelId, tenant.admin().getUser().getId(), "PA_b", Instant.now());

        // Act
        int removed = inTransaction(() -> repository.deleteByChannelIdAndUserId(channelId, userId));

        // Assert
        assertThat(removed).isZero();
        assertThat(rows(channelId)).isEqualTo(1);
    }

    @Test
    @DisplayName("The occupied channels are the ones with rows, each listed once")
    void findOccupiedChannelIds_returnsOnlyChannelsWithRowsWithoutDuplicates() throws Exception {
        // Arrange
        UUID emptyChannelId = UUID.fromString(createVoiceChannel("Empty"));
        UUID otherChannelId = UUID.fromString(createVoiceChannel("Other"));
        upsert(channelId, userId, "PA_a", Instant.now());
        upsert(channelId, tenant.admin().getUser().getId(), "PA_b", Instant.now());
        upsert(otherChannelId, userId, "PA_c", Instant.now());

        // Act
        List<UUID> occupied = repository.findOccupiedChannelIds();

        // Assert
        assertThat(occupied).contains(channelId, otherChannelId).doesNotContain(emptyChannelId);
        assertThat(occupied).doesNotHaveDuplicates();
    }

    private int upsert(UUID channel, UUID user, String sid, Instant joinedAt) {
        return inTransaction(() -> repository.upsertParticipant(channel, organizationId, user, sid, joinedAt));
    }

    private int inTransaction(java.util.function.Supplier<Integer> action) {
        Integer result = transactionTemplate.execute(status -> action.get());
        return result == null ? 0 : result;
    }

    private long rows(UUID channel) {
        return count("SELECT count(*) FROM kazan.chat_voice_participants WHERE channel_id = ?", channel);
    }

    private String sidOf(UUID channel, UUID user) {
        return jdbcTemplate.queryForObject("SELECT participant_sid FROM kazan.chat_voice_participants "
                + "WHERE channel_id = ? AND user_id = ?", String.class, channel, user);
    }

    private Instant joinedAtOf(UUID channel, UUID user) {
        return jdbcTemplate.queryForObject("SELECT joined_at FROM kazan.chat_voice_participants "
                + "WHERE channel_id = ? AND user_id = ?", java.sql.Timestamp.class, channel, user).toInstant();
    }

    private String createVoiceChannel(String name) throws Exception {
        String body = "{\"name\":\"" + name + "\",\"visibility\":\"PUBLIC\","
                + "\"purpose\":\"GENERAL\",\"type\":\"VOICE\"}";
        return read(mockMvc.perform(in(tenant, post("/kazan/chat/channels"), admin, body))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.id");
    }
}
