package com.korur.oba.apps.kalkan.page.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;

// 3. Java SDK
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.page.entity.KalkanPageTranslation;
import com.korur.oba.apps.kalkan.page.enums.KalkanLocale;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.dto.internal.ParsedMentions;
import com.korur.oba.shrine.mention.helper.MentionParser;
import com.korur.oba.shrine.mention.mock_data.MentionMocks;

/**
 * Purpose:
 * Pins how the bodies of a page's languages become the one text its mentions are read from: in the given order, on
 * separate lines, and with a code block that one language left open closed before the next language starts.
 *
 * Bigger picture:
 * The mention parser reads everything after an open code block as code, so without the closing a mistake in one
 * language would silently drop the mentions of the languages after it. The bodies can be confidential, so their text
 * must never reach the logs.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Kalkan page mapper helper")
class KalkanPageMapperHelperUnitTest {

    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LoggingService loggingService;

    private KalkanPageMapperHelper helper;

    @BeforeEach
    void setUp() {
        helper = new KalkanPageMapperHelper(userQueryService, loggingService);
    }

    // A page's text in one language, of which only the body matters here.
    private static KalkanPageTranslation aTranslation(KalkanLocale locale, String body) {
        return KalkanPageTranslation.builder().locale(locale).body(body).build();
    }

    @Nested
    @DisplayName("Joining the bodies of a page's languages")
    class JoinBodies {

        @Test
        @DisplayName("Two bodies are joined in the given order, each on its own line")
        void twoBodies_areJoinedInTheGivenOrderOnSeparateLines() {
            // Arrange: English is given before Turkish, the reverse of the locale order.
            KalkanPageTranslation english = aTranslation(KalkanLocale.EN, "Welcome");
            KalkanPageTranslation turkish = aTranslation(KalkanLocale.TR, "Merhaba");

            // Act: the bodies are joined.
            String joinedText = helper.joinBodies(List.of(english, turkish));

            // Assert: English still comes first, and Turkish starts on a new line.
            assertThat(joinedText).isEqualTo("Welcome\nMerhaba");
        }

        @Test
        @DisplayName("A page without a translation gives an empty text")
        void noTranslation_givesAnEmptyText() {
            // Arrange: the page has no text in any language.
            List<KalkanPageTranslation> noTranslations = List.of();

            // Act: the bodies are joined.
            String joinedText = helper.joinBodies(noTranslations);

            // Assert: there is nothing to read.
            assertThat(joinedText).isEmpty();
        }

        @Test
        @DisplayName("A translation without a body reads as an empty text")
        void nullBody_readsAsAnEmptyText() {
            // Arrange: the Turkish translation has no body.
            KalkanPageTranslation turkish = aTranslation(KalkanLocale.TR, null);
            KalkanPageTranslation english = aTranslation(KalkanLocale.EN, "Welcome");

            // Act: the bodies are joined.
            String joinedText = helper.joinBodies(List.of(turkish, english));

            // Assert: the missing body is an empty line, not the word "null".
            assertThat(joinedText).isEqualTo("\nWelcome");
        }

        @Test
        @DisplayName("A code block left open in one body is closed before the next body starts")
        void openCodeBlock_isClosedBeforeTheNextBody() {
            // Arrange: the Turkish body opens a code block and never closes it.
            KalkanPageTranslation turkish = aTranslation(KalkanLocale.TR, "Kurulum\n```\nmvn test");
            KalkanPageTranslation english = aTranslation(KalkanLocale.EN, "Setup");

            // Act: the bodies are joined.
            String joinedText = helper.joinBodies(List.of(turkish, english));

            // Assert: a closing fence stands on its own line between the two bodies.
            assertThat(joinedText).isEqualTo("Kurulum\n```\nmvn test\n```\nSetup");
        }

        @Test
        @DisplayName("A body whose code blocks are all closed stays as it was written")
        void closedCodeBlocks_leaveTheBodyUnchanged() {
            // Arrange: a body with two code blocks, both closed.
            String body = "Build\n```\nmvn test\n```\nthen\n```\nmvn verify\n```\nDone";
            KalkanPageTranslation english = aTranslation(KalkanLocale.EN, body);

            // Act: the only body is joined.
            String joinedText = helper.joinBodies(List.of(english));

            // Assert: no fence was added.
            assertThat(joinedText).isEqualTo(body);
        }

        @Test
        @DisplayName("Four backticks in a row open one code block, which is closed before the next body starts")
        void fourBackticks_countAsOneFence() {
            // Arrange: the fourth backtick belongs to no second fence, so the block stays open.
            KalkanPageTranslation turkish = aTranslation(KalkanLocale.TR, "````\nmvn test");
            KalkanPageTranslation english = aTranslation(KalkanLocale.EN, "Setup");

            // Act: the bodies are joined.
            String joinedText = helper.joinBodies(List.of(turkish, english));

            // Assert: a closing fence stands between the two bodies.
            assertThat(joinedText).isEqualTo("````\nmvn test\n```\nSetup");
        }

        @Test
        @DisplayName("A mention is found although the body before it left a code block open")
        void mentionAfterAnotherBodysOpenCodeBlock_isFound() {
            // Arrange
            // The Turkish body leaves a code block open; the English body after it names a colleague.
            UUID colleague = UUID.randomUUID();
            KalkanPageTranslation turkish = aTranslation(KalkanLocale.TR, "```\nmvn test");
            KalkanPageTranslation english = aTranslation(KalkanLocale.EN, "Ask " + MentionMocks.userToken(colleague));
            // The mentions are read by the parser the application uses.
            MentionParser mentionParser = new MentionParser(loggingService);

            // Act: the bodies are joined and read for mentions.
            ParsedMentions mentions = mentionParser.parse(helper.joinBodies(List.of(turkish, english)));

            // Assert: the colleague is mentioned.
            assertThat(mentions.userIds()).containsExactly(colleague);
        }

        @Test
        @DisplayName("A mention inside a code block is not found, whether the block is closed or left open")
        void mentionInsideACodeBlock_isNotFound() {
            // Arrange
            // The Turkish body names a user in a closed code block, the English body in one left open.
            KalkanPageTranslation turkish = aTranslation(KalkanLocale.TR,
                    "```\n" + MentionMocks.userToken(UUID.randomUUID()) + "\n```");
            KalkanPageTranslation english = aTranslation(KalkanLocale.EN,
                    "```\n" + MentionMocks.userToken(UUID.randomUUID()));
            // The mentions are read by the parser the application uses.
            MentionParser mentionParser = new MentionParser(loggingService);

            // Act: the bodies are joined and read for mentions.
            ParsedMentions mentions = mentionParser.parse(helper.joinBodies(List.of(turkish, english)));

            // Assert: nobody is mentioned.
            assertThat(mentions.userIds()).isEmpty();
        }

        @Test
        @DisplayName("The text of a body never reaches the logs")
        void bodyText_isNeverLogged() {
            // Arrange: two confidential bodies, one of which leaves a code block open.
            String turkishText = "gizli maaş listesi";
            String englishText = "confidential salary list";
            KalkanPageTranslation turkish = aTranslation(KalkanLocale.TR, "```\n" + turkishText);
            KalkanPageTranslation english = aTranslation(KalkanLocale.EN, englishText);

            // Act: the bodies are joined.
            helper.joinBodies(List.of(turkish, english));

            // Assert: no log argument holds either text, also not one inside an array of values.
            for (Invocation logCall : mockingDetails(loggingService).getInvocations()) {
                assertThat(Arrays.deepToString(logCall.getArguments())).doesNotContain(turkishText, englishText);
            }
        }
    }
}
