package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("The contract of writing mail")
class MailboxWriteControllerContractTest {

    private static final String MAIL = "{\"sendId\":\"7b1d3c52-7a7e-4c3e-9a55-0d6c3a1f2b10\","
            + "\"from\":\"own\",\"to\":\"%s\",\"subject\":\"Offer\",\"text\":\"Dear Berk\","
            + "\"draftId\":null,\"attachments\":[]}";

    private MailTestBench bench;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        bench.stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");
        bench.stalwart.answerMethod("EmailSubmission/set", "{\"created\":{\"sending\":{\"id\":\"s1\"}}}");
        mockMvc = MockMvcBuilders.standaloneSetup(new MailboxWriteController(bench.writeService,
                        bench.loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(bench.loggingService))
                .build();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private MockHttpServletRequestBuilder send(String path, String body) {
        return post(path).header(CommonConstant.HEADER_ORGANIZATION_ID, UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Nested
    @DisplayName("POST /mail/drafts")
    class SaveDraft {

        @Test
        @DisplayName("The answer has the new id and the undo")
        void draft_answersItsNewId() throws Exception {
            // Act and Assert: the id to continue with.
            mockMvc.perform(send("/mail/drafts", MAIL.formatted("")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.draftId").value("own.m9"))
                    .andExpect(jsonPath("$.data.undoToken").isNotEmpty());
        }
    }

    @Nested
    @DisplayName("POST /mail/messages")
    class SendMail {

        @Test
        @DisplayName("A sent mail answers the undo; a wrong recipient answers 422, so does a line break in one")
        void send_answersByRecipient() throws Exception {
            // Act and Assert: each recipient with its status.
            mockMvc.perform(send("/mail/messages", MAIL.formatted("berk@example.test")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.undoToken").isNotEmpty());
            mockMvc.perform(send("/mail/messages", MAIL.formatted("berk")))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.error.code").value("MAIL_VAL_004"));
            bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"final\","
                    + "\"deliveryStatus\":{\"bark@example.test\":{\"delivered\":\"no\"}}}]}");
            mockMvc.perform(send("/mail/messages", MAIL.formatted("bark@example.test")))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.error.code").value("MAIL_VAL_007"))
                    .andExpect(jsonPath("$.error.errorValues.recipients[0]").value("bark@example.test"));
            mockMvc.perform(send("/mail/messages", MAIL.formatted("berk@example.test\\nBcc: eve@example.test")))
                    .andExpect(status().is(422));
        }
    }

    @Nested
    @DisplayName("POST /mail/messages/{mailId}/reply")
    class ReplyToMail {

        @Test
        @DisplayName("An empty reply answers 422, a mail that is not there 404")
        void wrongReplies_areRefused() throws Exception {
            // Arrange: no such mail.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[]}");

            // Act and Assert: each with its status.
            mockMvc.perform(send("/mail/messages/own.m1/reply",
                            "{\"sendId\":\"7b1d3c52-7a7e-4c3e-9a55-0d6c3a1f2b10\",\"text\":\" \",\"attachments\":[]}"))
                    .andExpect(status().is(422));
            mockMvc.perform(send("/mail/messages/own.m1/reply",
                            "{\"sendId\":\"7b1d3c52-7a7e-4c3e-9a55-0d6c3a1f2b10\",\"text\":\"Hi\",\"attachments\":[]}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("MAIL_NOT_001"));
        }
    }

    @Nested
    @DisplayName("POST /mail/attachments")
    class UploadFile {

        @Test
        @DisplayName("The answer is the file as a mail takes it")
        void upload_answersTheFile() throws Exception {
            // Act and Assert: its id, name, type and size.
            mockMvc.perform(multipart("/mail/attachments")
                            .file(new MockMultipartFile("file", "offer.pdf", "application/pdf", new byte[]{1, 2}))
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, UUID.randomUUID()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value("blob-new"))
                    .andExpect(jsonPath("$.data.contentType").value("application/pdf"))
                    .andExpect(jsonPath("$.data.size").value(2));
        }
    }
}
