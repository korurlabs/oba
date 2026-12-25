package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// 3. Java SDK
import java.io.IOException;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("The contract of changing mail")
class MailboxChangeControllerContractTest {

    private MailTestBench bench;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-inbox\":true}}]}");
        bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m1\":null}}");
        mockMvc = MockMvcBuilders.standaloneSetup(new MailboxChangeController(bench.changeService,
                        bench.loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(bench.loggingService))
                .build();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private MockHttpServletRequestBuilder send(MockHttpServletRequestBuilder request, String body) {
        return request.header(CommonConstant.HEADER_ORGANIZATION_ID, UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Nested
    @DisplayName("POST /mail/messages/{mailId}/move")
    class MoveMail {

        @Test
        @DisplayName("The answer is the token that undoes it")
        void move_answersATokenThatWorks() throws Exception {
            // Act and Assert: the folder by the name the web app uses.
            mockMvc.perform(send(post("/mail/messages/own.m1/move"), "{\"folder\":\"blocked\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.undoToken").isNotEmpty());
        }

        @Test
        @DisplayName("Sent is refused with the code the web app knows")
        void sentFolder_answers422() throws Exception {
            // Act and Assert: nobody moves a mail there.
            mockMvc.perform(send(post("/mail/messages/own.m1/move"), "{\"folder\":\"sent\"}"))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.error.code").value("MAIL_VAL_002"));
        }

        @Test
        @DisplayName("A request without a folder is refused")
        void missingFolder_answers422() throws Exception {
            // Act and Assert: refused before the mail is looked for.
            mockMvc.perform(send(post("/mail/messages/own.m1/move"), "{}")).andExpect(status().is(422));
        }

        @ParameterizedTest
        @ValueSource(strings = {"m1", "own.", "own.a b"})
        @DisplayName("An id without the form of a mail's id answers 422")
        void malformedId_answers422(String mailId) throws Exception {
            // Act and Assert: refused before anything reads or logs it.
            mockMvc.perform(send(post("/mail/messages/" + mailId + "/move"), "{\"folder\":\"blocked\"}"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
    }

    @Nested
    @DisplayName("DELETE /mail/messages/{mailId}")
    class DeleteMail {

        @Test
        @DisplayName("The answer is the token that undoes it")
        void delete_answersAToken() throws Exception {
            // Act and Assert: 200, not 204, because the token is needed.
            mockMvc.perform(send(delete("/mail/messages/own.m1"), ""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.undoToken").isNotEmpty());
        }

        @ParameterizedTest
        @ValueSource(strings = {"m1", "own.", "own.a b"})
        @DisplayName("An id without the form of a mail's id answers 422")
        void malformedId_answers422(String mailId) throws Exception {
            // Act and Assert: refused before anything reads or logs it.
            mockMvc.perform(send(delete("/mail/messages/" + mailId), ""))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
    }

    @Nested
    @DisplayName("POST /mail/messages/{mailId}/read")
    class MarkRead {

        @Test
        @DisplayName("The answer is the token that undoes it")
        void read_answersAToken() throws Exception {
            // Act and Assert: a click too many can be taken back.
            mockMvc.perform(send(post("/mail/messages/own.m1/read"), ""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.undoToken").isNotEmpty());
        }

        @ParameterizedTest
        @ValueSource(strings = {"m1", "own.", "own.a b"})
        @DisplayName("An id without the form of a mail's id answers 422")
        void malformedId_answers422(String mailId) throws Exception {
            // Act and Assert: refused before anything reads or logs it.
            mockMvc.perform(send(post("/mail/messages/" + mailId + "/read"), ""))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
    }

    @Nested
    @DisplayName("POST /mail/messages/{mailId}/invitation-answer")
    class AnswerInvitation {

        private static final String PATH = "/mail/messages/own.m1/invitation-answer";

        @Test
        @DisplayName("The answer is the token that undoes it")
        void answer_answersAToken() throws Exception {
            // Arrange: an invitation that is in the calendar already.
            String event = MailTestBench.event("e1", "2026-12-28", "needs-action", "");
            bench.stalwart.answerMethod("Email/get", MailTestBench.INVITING_MAIL);
            bench.stalwart.answerMethod("CalendarEvent/parse", MailTestBench.parsed(event));
            bench.stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e1\"]}");
            bench.stalwart.answerMethod("CalendarEvent/get", MailTestBench.listed(event));
            bench.stalwart.answerMethod("CalendarEvent/set", "{\"updated\":{\"e1\":null}}");

            // Act and Assert: a wrong click can be taken back.
            mockMvc.perform(send(post(PATH), "{\"answer\":\"declined\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.undoToken").isNotEmpty());
        }

        @Test
        @DisplayName("A mail without an invitation answers 404 with the code the web app knows")
        void otherMail_answers404() throws Exception {
            // Act and Assert: there is nothing to answer.
            mockMvc.perform(send(post(PATH), "{\"answer\":\"accepted\"}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("MAIL_NOT_004"));
        }

        @Test
        @DisplayName("An answer that does not exist is refused")
        void unknownAnswer_answers400() throws Exception {
            // Act and Assert: only yes and no.
            mockMvc.perform(send(post(PATH), "{\"answer\":\"perhaps\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        }

        @Test
        @DisplayName("A request without an answer is refused")
        void missingAnswer_answers422() throws Exception {
            // Act and Assert: nothing to tell the organizer.
            mockMvc.perform(send(post(PATH), "{}"))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"m1", "own.", "own.a b"})
        @DisplayName("An id without the form of a mail's id answers 422")
        void malformedId_answers422(String mailId) throws Exception {
            // Act and Assert: refused before anything reads or logs it.
            mockMvc.perform(send(post("/mail/messages/" + mailId + "/invitation-answer"), "{\"answer\":\"accepted\"}"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
    }

    @Nested
    @DisplayName("POST /mail/undo")
    class UndoChange {

        @Test
        @DisplayName("The token of a change undoes it")
        void tokenOfAChange_answers200() throws Exception {
            // Arrange: a mail that was marked as read.
            String undoToken = bench.changeService.markRead("own.m1").undoToken();

            // Act and Assert: there is nothing more to say.
            mockMvc.perform(send(post("/mail/undo"), "{\"undoToken\":\"" + undoToken + "\"}"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("A request without a token is refused")
        void missingToken_answers422() throws Exception {
            // Act and Assert: nothing to undo.
            mockMvc.perform(send(post("/mail/undo"), "{}")).andExpect(status().is(422));
        }

        @Test
        @DisplayName("What cannot be undone answers 404 with the code the web app knows")
        void unknownToken_answers404() throws Exception {
            // Act and Assert: the code of an undo that comes too late.
            mockMvc.perform(send(post("/mail/undo"), "{\"undoToken\":\"abcd\"}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("MAIL_NOT_002"));
        }
    }
}
