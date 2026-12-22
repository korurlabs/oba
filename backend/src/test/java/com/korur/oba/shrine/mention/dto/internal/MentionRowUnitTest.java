package com.korur.oba.shrine.mention.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Pins that a stored mention never prints the label of its target.
 *
 * Bigger picture:
 * The label may name something the reader of a log may not see.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("A stored mention of a source")
class MentionRowUnitTest {

    @Nested
    @DisplayName("Describing the mention for a log")
    class ToString {

        @Test
        @DisplayName("The description names every field except the label")
        void labelledMention_leavesOutTheLabel() {
            // Arrange: a mention of a ticket whose title is private.
            UUID targetId = UUID.randomUUID();
            MentionRow mention = new MentionRow(MentionEntityType.TICKET, targetId, "salary review of Ada", 2, true,
                    Instant.parse("2026-12-20T09:00:00Z"));

            // Act
            String description = mention.toString();

            // Assert: the exact text also shows that the label is not there under any name.
            assertThat(description).isEqualTo("MentionRow[targetType=TICKET, targetId=" + targetId
                    + ", position=2, viaBroadcast=true, createdAt=2026-12-20T09:00:00Z]");
        }
    }
}
