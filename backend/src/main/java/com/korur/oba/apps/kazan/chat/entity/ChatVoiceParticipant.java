package com.korur.oba.apps.kazan.chat.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing a user connected to a voice channel's LiveKit room.
 *
 * A row mirrors a live connection LiveKit reported, so it is deleted for good when the connection ends: it
 * carries no audit value. One row per channel and user, since a user's new tab takes the place of the old
 * one; the session id tells a late leave of an old session from the current one. The channel is a plain ID
 * column, as on {@link ChatChannelMember}.
 */
@Entity
@Table(name = "chat_voice_participants", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ChatVoiceParticipant extends BaseEntity {

    // -------------Atts-----------//

    @Column(name = "channel_id", nullable = false)
    private UUID channelId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /**
     * LiveKit's session id of the user's latest join.
     */
    @Column(name = "participant_sid", length = 64, nullable = false)
    private String participantSid;

    /**
     * When LiveKit saw the user join, UTC.
     */
    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;
}
