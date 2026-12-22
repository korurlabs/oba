package com.korur.oba.shrine.mention.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Pins that the sync command keeps its own ordered copies of the users and never prints the text.
 *
 * Bigger picture:
 * Stored positions follow the order of the collections, and the text may be read only by readers of the source.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("The command that syncs the mentions of a source")
class MentionSyncCommandUnitTest {

    private MentionSyncCommand command(String text, List<UUID> extraUserIds, Set<UUID> broadcastUserIds) {
        return new MentionSyncCommand(UUID.randomUUID(), MentionEntityType.TICKET, UUID.randomUUID(),
                UUID.randomUUID(), text, extraUserIds, broadcastUserIds);
    }

    @Nested
    @DisplayName("Describing the command for a log")
    class ToString {

        @Test
        @DisplayName("The description names the ids and the user counts and never the text")
        void toString_leavesOutTheText() {
            // Arrange: a command with a text, one extra user and two broadcast users.
            MentionSyncCommand command = command("salary review of Ada", List.of(UUID.randomUUID()),
                    Set.of(UUID.randomUUID(), UUID.randomUUID()));

            // Act
            String description = command.toString();

            // Assert: the ids and counts are there, the text is not.
            assertThat(description)
                    .contains(command.organizationId().toString(), command.sourceId().toString(),
                            command.actorId().toString(), "sourceType=TICKET", "extraUsers=1", "broadcastUsers=2")
                    .doesNotContain("salary review of Ada");
        }
    }

    @Nested
    @DisplayName("Creating the command")
    class Construction {

        @Test
        @DisplayName("Both collections are copied in their order and cannot be changed afterwards")
        void collections_areCopiedInOrder() {
            // Arrange: collections in a known order that the caller still holds.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            UUID third = UUID.randomUUID();
            List<UUID> extraUserIds = new ArrayList<>(List.of(third, first, second));
            Set<UUID> broadcastUserIds = new LinkedHashSet<>(List.of(second, third, first));

            // Act: the command is created, then the caller empties its collections.
            MentionSyncCommand command = command(null, extraUserIds, broadcastUserIds);
            extraUserIds.clear();
            broadcastUserIds.clear();

            // Assert: the command keeps what it was given, in the same order.
            assertThat(command.extraUserIds()).containsExactly(third, first, second).isUnmodifiable();
            assertThat(command.broadcastUserIds()).containsExactly(second, third, first).isUnmodifiable();
        }

        @Test
        @DisplayName("A missing collection of extra or broadcast users is refused")
        void nullCollection_isRefused() {
            // Arrange: no users of either kind, given as empty collections where one is present.
            List<UUID> noExtraUsers = List.of();
            Set<UUID> noBroadcastUsers = Set.of();

            // Act and Assert: each collection is left out in turn.
            assertThatThrownBy(() -> command("text", null, noBroadcastUsers))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> command("text", noExtraUsers, null))
                    .isInstanceOf(NullPointerException.class);
        }
    }
}
