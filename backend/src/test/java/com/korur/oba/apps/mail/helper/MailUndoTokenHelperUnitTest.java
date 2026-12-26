package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.EventAnswer;
import com.korur.oba.apps.mail.dto.internal.MailRestore;
import com.korur.oba.apps.mail.dto.internal.MailUndo;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("The token that undoes a change")
class MailUndoTokenHelperUnitTest {

    private static final String RESTORE =
            "{\"mailId\":\"own.m1\",\"folderIds\":[\"f-inbox\"],\"movedTo\":\"f-junk\",\"keywords\":{\"$seen\":false}}";

    private final MailUndoTokenHelper helper = new MailUndoTokenHelper(JsonMapper.builder().build(),
            new LoggingService());

    private static String tokenOf(String content) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(content.getBytes(StandardCharsets.UTF_8));
    }

    @Nested
    @DisplayName("Writing it")
    class Write {

        @Test
        @DisplayName("What is written is read back, and the token fits into an address")
        void undo_isReadBack() {
            // Arrange: the undo of a move.
            MailUndo undo = helper.read(tokenOf("{\"restores\":[" + RESTORE + "]}"));

            // Act: write it.
            String token = helper.write(undo);

            // Assert: the same undo, in letters every address takes.
            assertThat(token).matches("[A-Za-z0-9_-]+");
            assertThat(helper.read(token)).isEqualTo(undo);
            assertThat(undo.restores()).containsExactly(
                    new MailRestore("own.m1", List.of("f-inbox"), "f-junk", Map.of("$seen", false)));
        }

        @Test
        @DisplayName("The undo of an answer needs no mail, because its mail can be gone or without a mark")
        void answerWithoutMail_isReadBack() {
            // Arrange: only an answer to give again.
            MailUndo undo = new MailUndo(null, new EventAnswer("uid-e1", "needs-action"), List.of());

            // Act and Assert: the same undo.
            assertThat(helper.read(helper.write(undo))).isEqualTo(undo);
        }
    }

    @Nested
    @DisplayName("Reading it")
    class Read {

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.apps.mail.helper.MailUndoTokenHelperUnitTest#wrongTokens")
        @DisplayName("Anything that is no token of Oba undoes nothing")
        void otherText_throwsNotFound(String what, String token) {
            // Act and Assert: the same answer for each.
            assertThatThrownBy(() -> helper.read(token)).isInstanceOf(NotFoundException.class);
        }
    }

    static List<Arguments> wrongTokens() {
        return List.of(Arguments.of("no Base64", "%%%"), Arguments.of("no JSON", tokenOf("hello")),
                Arguments.of("no list", tokenOf("{}")),
                Arguments.of("no mails", tokenOf("{\"restores\":[]}")), Arguments.of("the word null", tokenOf("null")),
                Arguments.of("an empty place among the mails", tokenOf("{\"restores\":[null]}")),
                Arguments.of("an empty place among the folders", tokenOf(
                        "{\"restores\":[{\"mailId\":\"own.m1\",\"folderIds\":[null],\"keywords\":{}}]}")),
                Arguments.of("free text as the sending", tokenOf(
                        "{\"submissionId\":\"any text\",\"restores\":[" + RESTORE + "]}")),
                Arguments.of("free text as the mail", tokenOf(
                        "{\"restores\":[{\"mailId\":\"any text\",\"folderIds\":[],\"keywords\":{}}]}")),
                Arguments.of("free text as a folder", tokenOf(
                        "{\"restores\":[{\"mailId\":\"own.m1\",\"folderIds\":[\"a/b\"],\"keywords\":{}}]}")),
                Arguments.of("free text as the folder it went to", tokenOf("{\"restores\":[{\"mailId\":\"own.m1\","
                        + "\"folderIds\":[],\"movedTo\":\"a/b\",\"keywords\":{}}]}")),
                Arguments.of("free text as a mark", tokenOf("{\"restores\":[{\"mailId\":\"own.m1\","
                        + "\"folderIds\":[],\"keywords\":{\"a/b\":true}}]}")),
                Arguments.of("a mail without its state", tokenOf("{\"restores\":[{\"mailId\":\"own.m1\"}]}")),
                Arguments.of("more mails than a change touches", tokenOf("{\"restores\":["
                        + String.join(",", Collections.nCopies(5, RESTORE)) + "]}")));
    }
}
