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
import java.util.Map;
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

    @Nested
    @DisplayName("Masking the code and the mentions of a text")
    class MaskCodeAndMentions {

        @Test
        @DisplayName("Code and every form of mention are blanked, and the words around them remain")
        void codeAndEveryTokenForm_areBlanked() {
            // Arrange: a text with inline code, a fenced block and each form of mention between plain words.
            UUID ticket = UUID.randomUUID();
            String inlineCode = "`<@here>`";
            String fencedCode = "```java\nrun();\n```";
            String unclosedFence = "```\nrest <@here>";
            String text = "run " + inlineCode + " then " + fencedCode
                    + " ask " + MentionMocks.userToken(UUID.randomUUID())
                    + " or <@everyone> or <@here> about " + MentionMocks.legacyTicketToken(ticket)
                    + " and " + MentionMocks.entityToken(MentionEntityType.TICKET, ticket) + " today\n"
                    + unclosedFence;
            // Act: the text is masked.
            String masked = parser.maskCodeAndMentions(text);
            // Assert: each code character and each whole mention is one space, and every other character is kept.
            assertThat(masked).isEqualTo("run " + " ".repeat(inlineCode.length())
                    + " then " + " ".repeat(fencedCode.length())
                    + " ask   or   or   about   and   today\n" + " ".repeat(unclosedFence.length()));
        }

        @Test
        @DisplayName("Each mention side by side or at an end becomes one space, and a malformed token is kept")
        void adjacentAndMalformedTokens_blankOnlyTheMentions() {
            // Arrange: two mentions side by side at the start, a broken token and a mention at the end.
            String text = MentionMocks.userToken(UUID.randomUUID()) + "<@here> <#123> "
                    + MentionMocks.legacyTicketToken(UUID.randomUUID());
            // Act: the text is masked.
            String masked = parser.maskCodeAndMentions(text);
            // Assert: each of the three mentions is one space and the broken token is unchanged.
            assertThat(masked).isEqualTo("   <#123>  ");
        }

        @Test
        @DisplayName("A token of an unknown type is blanked as well")
        void tokenOfUnknownType_isBlanked() {
            // Arrange: a text with a well-formed token whose type name does not exist.
            String text = "see <#nosuch:" + UUID.randomUUID() + "> now";
            // Act: the text is masked.
            String masked = parser.maskCodeAndMentions(text);
            // Assert: one space stands in place of the token.
            assertThat(masked).isEqualTo("see   now");
        }

        @Test
        @DisplayName("A missing or empty text reads as empty")
        void nullText_isEmpty() {
            // Act: a missing and an empty text are masked.
            String maskedMissing = parser.maskCodeAndMentions(null);
            String maskedEmpty = parser.maskCodeAndMentions("");
            // Assert: both outcomes are an empty text.
            assertThat(maskedMissing).isEmpty();
            assertThat(maskedEmpty).isEmpty();
        }
    }

    @Nested
    @DisplayName("Replacing the mentions of a text with readable text")
    class ReplaceMentions {

        private static final String BROADCAST_PREFIX = "@";

        @Test
        @DisplayName("A ticket takes the same text in both forms, also at the start, at the end and side by side")
        void bothTicketForms_takeTheSameText() {
            // Arrange: a text that starts and ends with a ticket and holds two tokens with nothing between them.
            UUID ticket = UUID.randomUUID();
            String legacyToken = MentionMocks.legacyTicketToken(ticket);
            String typedToken = MentionMocks.entityToken(MentionEntityType.TICKET, ticket);
            String text = legacyToken + typedToken + " blocks " + legacyToken + " and " + typedToken;
            Map<MentionToken, String> mentionTexts = Map.of(
                    new MentionToken(MentionEntityType.TICKET, ticket), "KAZ-1 Login");
            // Act: the mentions are replaced.
            String displayText = parser.replaceMentions(text, mentionTexts, BROADCAST_PREFIX);
            // Assert: all four tokens read as the ticket's text, and nothing around them is lost or added.
            assertThat(displayText).isEqualTo("KAZ-1 LoginKAZ-1 Login blocks KAZ-1 Login and KAZ-1 Login");
        }

        @Test
        @DisplayName("A mention whose ID is written in uppercase is replaced")
        void uppercaseIds_areReplaced() {
            // Arrange: a text that names a user and a ticket in both forms by uppercase IDs; both IDs hold letters.
            UUID user = UUID.fromString("3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b");
            UUID ticket = UUID.fromString("a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d");
            String uppercaseTicket = ticket.toString().toUpperCase(Locale.ROOT);
            String text = "<@" + user.toString().toUpperCase(Locale.ROOT) + "> took <#" + uppercaseTicket
                    + "> or <#ticket:" + uppercaseTicket + "> over";
            Map<MentionToken, String> mentionTexts = Map.of(
                    new MentionToken(MentionEntityType.USER, user), "@Ada",
                    new MentionToken(MentionEntityType.TICKET, ticket), "KAZ-1");
            // Act: the mentions are replaced.
            String displayText = parser.replaceMentions(text, mentionTexts, BROADCAST_PREFIX);
            // Assert: every mention reads as the text given for its usual ID.
            assertThat(displayText).isEqualTo("@Ada took KAZ-1 or KAZ-1 over");
        }

        @Test
        @DisplayName("A mention without a text stays as written, and so does a malformed token")
        void mentionWithoutText_staysAsWritten() {
            // Arrange: a text that names a user and a ticket, with a text for the ticket only.
            UUID ticket = UUID.randomUUID();
            String userToken = MentionMocks.userToken(UUID.randomUUID());
            String text = "ask " + userToken + " about " + MentionMocks.legacyTicketToken(ticket) + " <#123>";
            Map<MentionToken, String> mentionTexts = Map.of(
                    new MentionToken(MentionEntityType.TICKET, ticket), "KAZ-1");
            // Act: the mentions are replaced.
            String displayText = parser.replaceMentions(text, mentionTexts, BROADCAST_PREFIX);
            // Assert: the user token is unchanged and the ticket reads as its text.
            assertThat(displayText).isEqualTo("ask " + userToken + " about KAZ-1 <#123>");
        }

        @Test
        @DisplayName("A token inside code stays as written, and one outside it is replaced")
        void tokensInCode_stayAsWritten() {
            // Arrange: one ticket outside code, in inline code, in a fenced block and after a fence that never closes.
            UUID ticket = UUID.randomUUID();
            String token = MentionMocks.entityToken(MentionEntityType.TICKET, ticket);
            String inlineCode = "`" + token + " <@here>`";
            String fencedCode = "```java\n" + token + "\n```";
            String unclosedFence = "```\n" + token + " <@everyone>";
            Map<MentionToken, String> mentionTexts = Map.of(
                    new MentionToken(MentionEntityType.TICKET, ticket), "KAZ-1");
            String text = inlineCode + " " + token + "\n" + fencedCode + "\n" + token + "\n" + unclosedFence;
            // Act: the mentions are replaced.
            String displayText = parser.replaceMentions(text, mentionTexts, BROADCAST_PREFIX);
            // Assert: all code is unchanged and both tokens outside it read as the ticket's text.
            assertThat(displayText)
                    .isEqualTo(inlineCode + " KAZ-1\n" + fencedCode + "\nKAZ-1\n" + unclosedFence);
        }

        @ParameterizedTest
        @ValueSource(strings = {"nosuch", "user"})
        @DisplayName("A token whose type cannot be mentioned stays as written, also when its ID has a text")
        void unknownType_staysAsWritten(String typeName) {
            // Arrange: a token whose type name cannot be mentioned, with a text for a user of the same ID.
            UUID id = UUID.randomUUID();
            String text = "see <#" + typeName + ":" + id + "> now";
            Map<MentionToken, String> mentionTexts = Map.of(new MentionToken(MentionEntityType.USER, id), "@Ada");
            // Act: the mentions are replaced.
            String displayText = parser.replaceMentions(text, mentionTexts, BROADCAST_PREFIX);
            // Assert: the text is unchanged.
            assertThat(displayText).isEqualTo(text);
        }

        @Test
        @DisplayName("Everyone and here become the prefix followed by their word")
        void everyoneAndHere_takeThePrefix() {
            // Arrange: a text that mentions everyone and those online.
            String text = "Hi <@everyone> and <@here>!";
            // Act: the mentions are replaced without any mention text, with a prefix of its own.
            String displayText = parser.replaceMentions(text, Map.of(), "all:");
            // Assert: both read as the prefix and their word.
            assertThat(displayText).isEqualTo("Hi all:everyone and all:here!");
        }

        @Test
        @DisplayName("An inserted text is written as given and changes no other mention")
        void insertedTokenText_isNotReadAgain() {
            // Arrange: a user text that holds the ticket's token, a group reference, a backslash and a
            // backtick. That backtick would hide the ticket with the one at the end if the text were read again.
            UUID user = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            String userText = MentionMocks.legacyTicketToken(ticket) + " $1 \\ `";
            String text = MentionMocks.userToken(user) + " has " + MentionMocks.legacyTicketToken(ticket) + " `";
            Map<MentionToken, String> mentionTexts = Map.of(
                    new MentionToken(MentionEntityType.USER, user), userText,
                    new MentionToken(MentionEntityType.TICKET, ticket), "KAZ-1");
            // Act: the mentions are replaced.
            String displayText = parser.replaceMentions(text, mentionTexts, BROADCAST_PREFIX);
            // Assert: the user text is unchanged, and only the ticket of the original text reads as its own text.
            assertThat(displayText).isEqualTo(userText + " has KAZ-1 `");
        }

        @Test
        @DisplayName("A missing or empty text reads as empty")
        void nullText_isEmpty() {
            // Act: the mentions of a missing and of an empty text are replaced.
            String displayMissing = parser.replaceMentions(null, Map.of(), BROADCAST_PREFIX);
            String displayEmpty = parser.replaceMentions("", Map.of(), BROADCAST_PREFIX);
            // Assert: both outcomes are an empty text.
            assertThat(displayMissing).isEmpty();
            assertThat(displayEmpty).isEmpty();
        }
    }
}
