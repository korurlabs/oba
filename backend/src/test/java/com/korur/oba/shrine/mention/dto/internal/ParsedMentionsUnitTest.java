package com.korur.oba.shrine.mention.dto.internal;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

@DisplayName("Parsed mentions")
class ParsedMentionsUnitTest {

    @Nested
    @DisplayName("Picking the mentioned entities of one type")
    class EntityIdsOf {

        @Test
        @DisplayName("Only the entities of the asked type are given, in text order")
        void mixedTypes_giveOnlyTheAskedTypeInTextOrder() {
            // Arrange: a text that names two tickets, with a relation before and a policy between them.
            UUID relation = UUID.randomUUID();
            UUID firstTicket = UUID.randomUUID();
            UUID policy = UUID.randomUUID();
            UUID secondTicket = UUID.randomUUID();
            ParsedMentions mentions = new ParsedMentions(List.of(), false, false, List.of(
                    new MentionToken(MentionEntityType.RELATION, relation),
                    new MentionToken(MentionEntityType.TICKET, firstTicket),
                    new MentionToken(MentionEntityType.COMPLIANCE_POLICY, policy),
                    new MentionToken(MentionEntityType.TICKET, secondTicket)));
            // Act: the tickets are asked for.
            List<UUID> mentionedTickets = mentions.entityIdsOf(MentionEntityType.TICKET);
            // Assert: both tickets are given, first to last, in a list that nobody can change.
            assertThat(mentionedTickets).containsExactly(firstTicket, secondTicket).isUnmodifiable();
        }

        @Test
        @DisplayName("A type that no entity has gives nothing, also for users, who are listed apart from the entities")
        void typeNotMentioned_givesNoIds() {
            // Arrange: a text that names one user and one ticket.
            UUID user = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            ParsedMentions mentions = new ParsedMentions(List.of(user), false, false,
                    List.of(new MentionToken(MentionEntityType.TICKET, ticket)));
            // Act: the relations and the users are asked for.
            List<UUID> mentionedRelations = mentions.entityIdsOf(MentionEntityType.RELATION);
            List<UUID> mentionedUsers = mentions.entityIdsOf(MentionEntityType.USER);
            // Assert: neither is given, although the text names a user.
            assertThat(mentionedRelations).isEmpty();
            assertThat(mentionedUsers).isEmpty();
        }
    }
}
