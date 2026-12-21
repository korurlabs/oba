package com.korur.oba.apps.kazan.chat.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatUserResponse;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.helper.MentionParser;
import com.korur.oba.shrine.mention.mock_data.MentionMocks;

@ExtendWith(MockitoExtension.class)
@DisplayName("Chat text helper")
class ChatTextHelperUnitTest {

    @Mock
    private LoggingService loggingService;

    private ChatTextHelper helper;

    @BeforeEach
    void setUp() {
        helper = new ChatTextHelper(new MentionParser(loggingService), loggingService);
    }

    /** Ada Lovelace, an active member of the organization. */
    private static ChatUserResponse anActiveMember(UUID userId) {
        return new ChatUserResponse(userId, "Ada", "Lovelace", "ada@example.com", true);
    }

    /** Someone who has left the organization, with a name and an email address still on file. */
    private static ChatUserResponse aFormerMember(UUID userId) {
        return new ChatUserResponse(userId, "Old", "Member", "old@example.com", false);
    }

    @Nested
    @DisplayName("Finding the ticket keys typed in a text")
    class ExtractTicketKeys {

        @Test
        @DisplayName("Typed keys are returned as typed, once each and in text order")
        void typedKeys_areReturnedAsTypedAndDistinct() {
            // Arrange: a text that types two keys, one of them twice.
            String content = "Fixed acme-218 and ACME-300, also acme-218 again";
            // Act: the keys are looked for.
            List<String> ticketKeys = helper.extractTicketKeys(content);
            // Assert: each key is listed once, as it was typed.
            assertThat(ticketKeys).containsExactly("acme-218", "ACME-300");
        }

        @Test
        @DisplayName("A key inside code or inside a ticket token does not count")
        void keysInCodeAndInsideTokens_areIgnored() {
            // Arrange: keys in inline and fenced code, and a ticket whose ID starts with the key-like abcdef12-3456.
            UUID ticket = UUID.fromString("abcdef12-3456-4789-8abc-def123456789");
            String content = "`ACME-1` ```\nFPX-2\n``` " + MentionMocks.legacyTicketToken(ticket);
            // Act: the keys are looked for.
            List<String> ticketKeys = helper.extractTicketKeys(content);
            // Assert: none is found.
            assertThat(ticketKeys).isEmpty();
        }

        @Test
        @DisplayName("A key-like part of a typed token's ID does not count, and a real key beside it does")
        void falseKeyInTypedToken_isIgnored() {
            // Arrange: a typed ticket token whose ID looks like it holds a key, between two real keys.
            String token = "<#ticket:abcdef12-3456-4789-8abc-def123456789>";
            String content = "ACME-218" + token + "ACME-300";
            // Act: the keys are looked for in the token alone and in the whole text.
            List<String> ticketKeysOfTheToken = helper.extractTicketKeys(token);
            List<String> ticketKeysOfTheText = helper.extractTicketKeys(content);
            // Assert: the token gives no key and the real keys are found.
            assertThat(ticketKeysOfTheToken).isEmpty();
            assertThat(ticketKeysOfTheText).containsExactly("ACME-218", "ACME-300");
        }

        @Test
        @DisplayName("A missing text holds no ticket keys")
        void nullContent_isEmpty() {
            // Act: the keys of a missing text are looked for.
            List<String> ticketKeys = helper.extractTicketKeys(null);
            // Assert: none is found.
            assertThat(ticketKeys).isEmpty();
        }
    }

    @Nested
    @DisplayName("Giving a typed ticket key its stored form")
    class NormalizeTicketKey {

        @Test
        @DisplayName("A key typed in lower case becomes upper case")
        void lowerCaseKey_becomesUpperCase() {
            // Act: a key typed in lower case is normalized.
            String storedKey = helper.normalizeTicketKey("acme-218");
            // Assert: it has the form that tickets are stored under.
            assertThat(storedKey).isEqualTo("ACME-218");
        }
    }

    @Nested
    @DisplayName("Writing a message as plain text")
    class RenderPlain {

        @Test
        @DisplayName("Users read as their name or else their email address, and a ticket as its key and title")
        void tokens_renderAsNamesAndTicketSnapshots() {
            // Arrange: a text that names a member, a member without a name, those online and a ticket.
            UUID member = UUID.randomUUID();
            UUID memberWithoutName = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            Map<UUID, ChatUserResponse> users = Map.of(
                    member, anActiveMember(member),
                    memberWithoutName, new ChatUserResponse(memberWithoutName, null, " ", "nn@example.com", true));
            String content = MentionMocks.userToken(member) + " " + MentionMocks.userToken(memberWithoutName)
                    + " <@here> " + MentionMocks.legacyTicketToken(ticket);
            // Act: the message is rendered.
            String displayText = helper.renderPlain(content, users, Map.of(ticket, "ACME-218 Mobile menu"));
            // Assert: every token reads as its text.
            assertThat(displayText).isEqualTo("@Ada Lovelace @nn@example.com @here ACME-218 Mobile menu");
        }

        @Test
        @DisplayName("A former member, a missing user and a ticket without a label read as unknown")
        void formerMemberMissingUserAndMissingTicket_renderAsUnknown() {
            // Arrange: a text that names someone who left, a user nobody knows and a ticket without a label.
            UUID former = UUID.randomUUID();
            Map<UUID, ChatUserResponse> users = Map.of(former, aFormerMember(former));
            String content = MentionMocks.userToken(former) + " " + MentionMocks.userToken(UUID.randomUUID()) + " "
                    + MentionMocks.legacyTicketToken(UUID.randomUUID());
            // Act: the message is rendered.
            String displayText = helper.renderPlain(content, users, Map.of());
            // Assert: no name, ID or raw token is shown.
            assertThat(displayText).isEqualTo("@unknown member @unknown member #unknown ticket");
        }

        @Test
        @DisplayName("A token inside code stays as written")
        void tokensInCode_stayAsWritten() {
            // Arrange: a text whose only token stands in inline code.
            String content = "`" + MentionMocks.userToken(UUID.randomUUID()) + "`";
            // Act: the message is rendered.
            String displayText = helper.renderPlain(content, Map.of(), Map.of());
            // Assert: the text is unchanged.
            assertThat(displayText).isEqualTo(content);
        }

        @Test
        @DisplayName("A ticket reads the same in both token forms, with a label and without one")
        void bothTicketForms_renderTheSameText() {
            // Arrange: the same ticket in its older and in its typed form.
            UUID ticket = UUID.randomUUID();
            String legacyContent = "see " + MentionMocks.legacyTicketToken(ticket) + " now";
            String typedContent = "see " + MentionMocks.entityToken(MentionEntityType.TICKET, ticket) + " now";
            Map<UUID, String> ticketLabels = Map.of(ticket, "ACME-218 Mobile menu");
            // Act: both texts are rendered with the label and without it.
            String legacyWithLabel = helper.renderPlain(legacyContent, Map.of(), ticketLabels);
            String typedWithLabel = helper.renderPlain(typedContent, Map.of(), ticketLabels);
            String legacyWithoutLabel = helper.renderPlain(legacyContent, Map.of(), Map.of());
            String typedWithoutLabel = helper.renderPlain(typedContent, Map.of(), Map.of());
            // Assert: the form makes no difference.
            assertThat(legacyWithLabel).isEqualTo("see ACME-218 Mobile menu now");
            assertThat(typedWithLabel).isEqualTo(legacyWithLabel);
            assertThat(legacyWithoutLabel).isEqualTo("see #unknown ticket now");
            assertThat(typedWithoutLabel).isEqualTo(legacyWithoutLabel);
        }

        @ParameterizedTest
        @ValueSource(strings = {"compliance_policy", "nosuch"})
        @DisplayName("A token of another or an unknown type stays as written, also when its ID has a label")
        void otherEntityTypes_stayAsWritten(String typeName) {
            // Arrange: a token that names no ticket, with a ticket label for the same ID.
            UUID entity = UUID.randomUUID();
            String content = "see <#" + typeName + ":" + entity + "> now";
            // Act: the message is rendered.
            String displayText = helper.renderPlain(content, Map.of(), Map.of(entity, "ACME-218 Mobile menu"));
            // Assert: the text is unchanged.
            assertThat(displayText).isEqualTo(content);
        }

        @Test
        @DisplayName("A member with neither a name nor an email address reads as unknown")
        void memberWithoutNameOrEmail_rendersAsUnknown() {
            // Arrange: a text that names an active member of whom nothing is on file.
            UUID member = UUID.randomUUID();
            Map<UUID, ChatUserResponse> users = Map.of(
                    member, new ChatUserResponse(member, null, null, null, true));
            // Act: the message is rendered.
            String displayText = helper.renderPlain(MentionMocks.userToken(member), users, Map.of());
            // Assert: the reader sees an unknown member, not the word null.
            assertThat(displayText).isEqualTo("@unknown member");
        }

        @Test
        @DisplayName("A missing text reads as empty")
        void nullContent_isEmpty() {
            // Act: a missing message is rendered.
            String displayText = helper.renderPlain(null, Map.of(), Map.of());
            // Assert: there is nothing to show.
            assertThat(displayText).isEmpty();
        }
    }

    @Nested
    @DisplayName("Writing only the users of a message as plain text")
    class RenderUsersPlain {

        @Test
        @DisplayName("Users and everyone read as names, while ticket tokens and code stay as written")
        void usersEveryoneTicketAndCode_onlyUsersAndEveryoneAreWrittenOut() {
            // Arrange: a text that names a member, everyone and a ticket, and shows the member's token as code.
            UUID member = UUID.randomUUID();
            String ticketToken = MentionMocks.legacyTicketToken(UUID.randomUUID());
            String tokenAsCode = "`" + MentionMocks.userToken(member) + "`";
            String content = MentionMocks.userToken(member) + " <@everyone> " + ticketToken + " " + tokenAsCode;
            // Act: the users of the message are rendered.
            String displayText = helper.renderUsersPlain(content, Map.of(member, anActiveMember(member)));
            // Assert: only the user and everyone are written out.
            assertThat(displayText).isEqualTo("@Ada Lovelace @everyone " + ticketToken + " " + tokenAsCode);
        }

        @Test
        @DisplayName("Both ticket forms stay as written, and the users around them are still named")
        void bothTicketForms_stayAsWritten() {
            // Arrange: a text that names a member before one ticket in both forms.
            UUID member = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            String ticketTokens = MentionMocks.legacyTicketToken(ticket) + " "
                    + MentionMocks.entityToken(MentionEntityType.TICKET, ticket);
            String content = MentionMocks.userToken(member) + " " + ticketTokens;
            // Act: the users of the message are rendered.
            String displayText = helper.renderUsersPlain(content, Map.of(member, anActiveMember(member)));
            // Assert: the member is named and both ticket tokens are unchanged.
            assertThat(displayText).isEqualTo("@Ada Lovelace " + ticketTokens);
        }

        @ParameterizedTest
        @ValueSource(strings = {"compliance_policy", "nosuch"})
        @DisplayName("A token of another or an unknown type stays as written")
        void otherEntityTypes_stayAsWritten(String typeName) {
            // Arrange: a token that names neither a user nor a ticket.
            String content = "see <#" + typeName + ":" + UUID.randomUUID() + "> now";
            // Act: the users of the message are rendered.
            String displayText = helper.renderUsersPlain(content, Map.of());
            // Assert: the text is unchanged.
            assertThat(displayText).isEqualTo(content);
        }

        @Test
        @DisplayName("A missing user and a former member read as unknown")
        void unknownMember_rendersAsUnknown() {
            // Arrange: a text that names a user nobody knows and someone who left.
            UUID former = UUID.randomUUID();
            String content = MentionMocks.userToken(UUID.randomUUID()) + " " + MentionMocks.userToken(former);
            // Act: the users of the message are rendered.
            String displayText = helper.renderUsersPlain(content, Map.of(former, aFormerMember(former)));
            // Assert: neither a name nor a raw token is shown.
            assertThat(displayText).isEqualTo("@unknown member @unknown member");
        }

        @Test
        @DisplayName("A missing text reads as empty")
        void nullContent_isEmpty() {
            // Act: the users of a missing message are rendered.
            String displayText = helper.renderUsersPlain(null, Map.of());
            // Assert: there is nothing to show.
            assertThat(displayText).isEmpty();
        }
    }

    @Nested
    @DisplayName("Cutting a text to a length")
    class Truncate {

        @Test
        @DisplayName("A text that fits is kept without a suffix")
        void shortText_isKept() {
            // Act: a text of exactly the allowed length is cut.
            String fittingText = helper.truncate("abc", 3, "…");
            // Assert: it is unchanged.
            assertThat(fittingText).isEqualTo("abc");
        }

        @Test
        @DisplayName("A text that is too long is cut and gets the suffix")
        void longText_isCutWithSuffix() {
            // Act: a text of one character too many is cut.
            String fittingText = helper.truncate("abcd", 3, "…");
            // Assert: the allowed characters remain, followed by the suffix.
            assertThat(fittingText).isEqualTo("abc…");
        }

        @Test
        @DisplayName("A cut in the middle of an emoji leaves the whole emoji out")
        void cutInsideSurrogatePair_keepsThePairWhole() {
            // Arrange: "ab" followed by one emoji of two UTF-16 units; a cut at 3 would split it.
            String text = "ab😀c";
            // Act: the text is cut there.
            String fittingText = helper.truncate(text, 3, "");
            // Assert: no half of the emoji remains.
            assertThat(fittingText).isEqualTo("ab");
        }

        @Test
        @DisplayName("A missing text reads as empty and gets no suffix")
        void nullText_isEmpty() {
            // Act: a missing text is cut.
            String fittingText = helper.truncate(null, 3, "…");
            // Assert: there is nothing to show.
            assertThat(fittingText).isEmpty();
        }
    }
}
