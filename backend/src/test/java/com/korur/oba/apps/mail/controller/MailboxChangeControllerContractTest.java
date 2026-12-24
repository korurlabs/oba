package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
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
        @DisplayName("Sent is refused with 422, a missing folder too")
        void wrongFolders_areRefused() throws Exception {
            // Act and Assert: each with its status.
            mockMvc.perform(send(post("/mail/messages/own.m1/move"), "{\"folder\":\"sent\"}"))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.error.code").value("MAIL_VAL_002"));
            mockMvc.perform(send(post("/mail/messages/own.m1/move"), "{}")).andExpect(status().is(422));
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
    }

    @Nested
    @DisplayName("POST /mail/messages/{mailId}/invitation-answer")
    class AnswerInvitation {

        @Test
        @DisplayName("Without an invitation 404 with its own code, an unknown answer 400")
        void wrongRequests_areRefused() throws Exception {
            // Act and Assert: each with its status.
            mockMvc.perform(send(post("/mail/messages/own.m1/invitation-answer"), "{\"answer\":\"accepted\"}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("MAIL_NOT_004"));
            mockMvc.perform(send(post("/mail/messages/own.m1/invitation-answer"), "{\"answer\":\"maybe\"}"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("POST /mail/undo")
    class UndoChange {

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
