package com.korur.oba.shrine.mention.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.mention.dto.internal.MentionToken;
import com.korur.oba.shrine.mention.dto.internal.ParsedMentions;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.mock_data.MentionMocks;

@ExtendWith(MockitoExtension.class)
@DisplayName("Mention parser")
class MentionParserUnitTest {

    private static final ParsedMentions NO_MENTIONS = new ParsedMentions(List.of(), false, false, List.of());

    @Mock
    private LoggingService loggingService;

    private MentionParser parser;

    @BeforeEach
    void setUp() {
        parser = new MentionParser(loggingService);
    }

    @Nested
    @DisplayName("Reading the mentions of a text")
    class Parse {

        @Test
        @DisplayName("Users, everyone, here and a ticket in its older form are all read, in text order")
        void userEveryoneHereAndLegacyTicketTokens_areReadInOrder() {
            // Arrange: a text that names two users, everyone, those online and a ticket in its older form.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            String text = "Hi " + MentionMocks.userToken(first) + " and " + MentionMocks.userToken(second)
                    + " <@everyone> `\n<@here>` see " + MentionMocks.legacyTicketToken(ticket);
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: both users come first to last, both flags are set, and the ticket is found.
            assertThat(mentions.userIds()).containsExactly(first, second);
            assertThat(mentions.mentionsEveryone()).isTrue();
            assertThat(mentions.mentionsHere()).isTrue();
            assertThat(mentions.entities()).containsExactly(new MentionToken(MentionEntityType.TICKET, ticket));
        }

        @Test
        @DisplayName("A user or ticket mentioned twice counts once")
        void repeatedTokens_countOnce() {
            // Arrange: a text that names one user twice and one ticket twice.
            UUID user = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            String text = MentionMocks.userToken(user) + MentionMocks.userToken(user)
                    + MentionMocks.legacyTicketToken(ticket) + MentionMocks.legacyTicketToken(ticket);
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: the user and the ticket are each listed once.
            assertThat(mentions.userIds()).containsExactly(user);
            assertThat(mentions.entities()).containsExactly(new MentionToken(MentionEntityType.TICKET, ticket));
        }

        @Test
        @DisplayName("A malformed token is plain text")
        void malformedTokens_areReadAsPlainText() {
            // Act: a text with five broken tokens is read.
            ParsedMentions mentions = parser.parse("<@not-a-uuid> <#123> <@Everyone> <@ here> <@`x`here>");
            // Assert: none of them is a mention.
            assertThat(mentions).isEqualTo(NO_MENTIONS);
        }

        @Test
        @DisplayName("A token inside inline code is plain text")
        void tokensInInlineCode_areReadAsPlainText() {
            // Arrange: a text whose only tokens stand in inline code.
            String text = "`" + MentionMocks.userToken(UUID.randomUUID()) + "` and `<@everyone>`";
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: nobody is mentioned.
            assertThat(mentions).isEqualTo(NO_MENTIONS);
        }

        @Test
        @DisplayName("A token inside a fenced block with a language is plain text, and one after the block is read")
        void tokensInFencedCodeWithLanguage_areReadAsPlainText() {
            // Arrange: a text with a ticket inside a Java code block and a mention after it.
            String text = "```java\n" + MentionMocks.legacyTicketToken(UUID.randomUUID()) + "\n```\n<@here>";
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: the ticket is ignored and the mention after the block counts.
            assertThat(mentions)
                    .isEqualTo(new ParsedMentions(List.of(), false, true, List.of()));
        }

        @Test
        @DisplayName("A fenced block that is never closed runs to the end of the text")
        void tokensAfterUnclosedFence_areReadAsPlainText() {
            // Arrange: a text that names a user after a fence that never closes.
            String text = "look\n```\n" + MentionMocks.userToken(UUID.randomUUID());
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: the user is not mentioned.
            assertThat(mentions).isEqualTo(NO_MENTIONS);
        }

        @Test
        @DisplayName("A missing text has no mentions")
        void nullText_hasNoMentions() {
            // Act: a missing text is read.
            ParsedMentions mentions = parser.parse(null);
            // Assert: it mentions nobody and nothing.
            assertThat(mentions).isEqualTo(NO_MENTIONS);
        }

        @Test
        @DisplayName("Tickets in the older form and typed policies between users keep the order of the text")
        void legacyTicketAndTypedPolicyTokens_keepTextOrder() {
            // Arrange: a text that names a ticket, a policy and another ticket, with two users in between.
            MentionToken firstTicket = new MentionToken(MentionEntityType.TICKET, UUID.randomUUID());
            MentionToken policy = new MentionToken(MentionEntityType.COMPLIANCE_POLICY, UUID.randomUUID());
            MentionToken secondTicket = new MentionToken(MentionEntityType.TICKET, UUID.randomUUID());
            UUID firstUser = UUID.randomUUID();
            UUID secondUser = UUID.randomUUID();
            String text = MentionMocks.legacyTicketToken(firstTicket.id())
                    + MentionMocks.userToken(firstUser) + MentionMocks.entityToken(policy.type(), policy.id())
                    + MentionMocks.userToken(secondUser)
                    + MentionMocks.legacyTicketToken(secondTicket.id());
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: users and entities each keep the order of the text.
            assertThat(mentions.userIds()).containsExactly(firstUser, secondUser);
            assertThat(mentions.entities()).containsExactly(firstTicket, policy, secondTicket);
        }

        @Test
        @DisplayName("One ticket written in both the older and the typed form counts once")
        void legacyAndTypedTokenOfOneTicket_countOnce() {
            // Arrange: a text that names one ticket in both forms.
            UUID ticket = UUID.randomUUID();
            String text = MentionMocks.legacyTicketToken(ticket) + " "
                    + MentionMocks.entityToken(MentionEntityType.TICKET, ticket);
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: the ticket is listed once.
            assertThat(mentions.entities()).containsExactly(new MentionToken(MentionEntityType.TICKET, ticket));
        }

        @ParameterizedTest
        @ValueSource(strings = {"user", "nosuch", "TICKET", "Ticket", "compliance-policy"})
        @DisplayName("A token whose type is not the exact name of a mentionable type is plain text")
        void nonTargetOrUnknownType_isPlainText(String typeName) {
            // Arrange: a well-formed token whose type name cannot be mentioned.
            String text = "<#" + typeName + ":" + UUID.randomUUID() + ">";
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: the token is not a mention.
            assertThat(mentions).isEqualTo(NO_MENTIONS);
        }

        @ParameterizedTest
        @ValueSource(strings = {"<#ticket:123>", "<#ticket: 3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b>",
                "<#ticket:3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b", "<#ticket:3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6>"})
        @DisplayName("A typed token with a malformed ID or without its closing bracket is plain text")
        void malformedEntityIds_arePlainText(String text) {
            // Act: a text with only a malformed ticket token is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: the token is not a mention.
            assertThat(mentions).isEqualTo(NO_MENTIONS);
        }

        @Test
        @DisplayName("An ID written in uppercase names the same user or ticket")
        void uppercaseUuids_areRead() {
            // Arrange: a text that names a user and a ticket by uppercase IDs.
            UUID user = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            String text = "<@" + user.toString().toUpperCase(Locale.ROOT) + "> <#ticket:"
                    + ticket.toString().toUpperCase(Locale.ROOT) + ">";
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: both are found under their usual IDs.
            assertThat(mentions.userIds()).containsExactly(user);
            assertThat(mentions.entities()).containsExactly(new MentionToken(MentionEntityType.TICKET, ticket));
        }

        @Test
        @DisplayName("A typed token inside inline or fenced code is plain text")
        void typedTokenInCode_isPlainText() {
            // Arrange: a text that shows one ticket token in inline code and in a fenced block.
            String token = MentionMocks.entityToken(MentionEntityType.TICKET, UUID.randomUUID());
            String text = "`" + token + "` and\n```\n" + token + "\n```";
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: the ticket is not mentioned.
            assertThat(mentions).isEqualTo(NO_MENTIONS);
        }

        @Test
        @DisplayName("Inline code after a fenced block does not hide the mention between them")
        void inlineCodeAfterFencedCode_isHiddenOnTheMaskedText() {
            // Arrange: hiding inline code first would pair a fence backtick with the inline one and lose a user.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            String text = "```\ncode\n``` " + MentionMocks.userToken(first) + " `x` " + MentionMocks.userToken(second);
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text);
            // Assert: both users around the inline code are mentioned.
            assertThat(mentions.userIds()).containsExactly(first, second);
        }

        @Test
        @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
        @DisplayName("Many tickets whose IDs share one hash are all read quickly, in text order")
        void manyEntityIdsWithOneHash_areReadInOrder() {
            // Arrange: a text of 100,000 tickets in ID order; the equal halves of each ID cancel out to one hash.
            StringBuilder text = new StringBuilder();
            for (long half = 1; half <= 100_000; half++) {
                text.append(MentionMocks.entityToken(MentionEntityType.TICKET, new UUID(0, (half << 32) | half)));
            }
            // Act: the text is read.
            ParsedMentions mentions = parser.parse(text.toString());
            // Assert: every ticket is listed, still in ID order.
            assertThat(mentions.entities()).hasSize(100_000).isSorted();
        }
    }
}
