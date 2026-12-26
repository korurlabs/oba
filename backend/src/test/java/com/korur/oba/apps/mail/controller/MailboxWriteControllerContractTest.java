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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;

import static org.assertj.core.api.Assertions.assertThat;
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
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.draftId").value("own.m9"))
                    .andExpect(jsonPath("$.data.undoToken").isNotEmpty());
        }
    }

    @Nested
    @DisplayName("POST /mail/messages")
    class SendMail {

        @Test
        @DisplayName("A sent mail answers the undo")
        void sentMail_answersTheUndo() throws Exception {
            // Act and Assert: the token that calls it back.
            mockMvc.perform(send("/mail/messages", MAIL.formatted("berk@example.test")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.outcome").value("sent"))
                    .andExpect(jsonPath("$.data.undoToken").isNotEmpty());
        }

        @Test
        @DisplayName("A recipient that is no address answers 422 with its code")
        void wrongRecipient_answers422() throws Exception {
            // Act and Assert: the code the web app shows a text for.
            mockMvc.perform(send("/mail/messages", MAIL.formatted("berk")))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.error.code").value("MAIL_VAL_004"));
        }

        @Test
        @DisplayName("To and Cc are lists, and a missing Cc is nobody")
        void severalRecipients_areInTheirLists() throws Exception {
            // Arrange: two people in To and one in Cc.
            String mail = MAIL.replace("\"to\":\"%s\"",
                    "\"to\":[\"berk@example.test\",\"can@other.test\"],\"cc\":[\"eve@other.test\"]");

            // Act: send it, and one as the older page writes it.
            mockMvc.perform(send("/mail/messages", mail)).andExpect(status().isOk());
            mockMvc.perform(send("/mail/drafts", MAIL.formatted("dan@other.test"))).andExpect(status().isCreated());

            // Assert: the server got the same lists, and without anybody in Cc no such field.
            List<JsonNode> calls = bench.stalwart.callsOf("Email/set");
            JsonNode sent = calls.getFirst().path("create").path("mail");
            JsonNode draft = calls.getLast().path("create").path("mail");
            assertThat(sent.path("to").toString()).contains("berk@example.test", "can@other.test");
            assertThat(sent.path("cc").toString()).contains("eve@other.test");
            assertThat(draft.path("to").toString()).contains("dan@other.test");
            assertThat(draft.has("cc")).isFalse();
        }

        @Test
        @DisplayName("A line break in one of several addresses is refused")
        void lineBreakInAnAddress_isRefused() throws Exception {
            // Act and Assert: it could start another header.
            mockMvc.perform(send("/mail/messages", MAIL.replace("\"to\":\"%s\"",
                            "\"to\":[\"berk@example.test\"],\"cc\":[\"eve@other.test\\r\\nBcc: x\"]")))
                    .andExpect(status().is(422));
        }

        @Test
        @DisplayName("An address without a mailbox is named, and the answer says that nobody got the mail")
        void unknownMailbox_isNamed() throws Exception {
            // Arrange: the server turned the address down.
            bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"final\","
                    + "\"deliveryStatus\":{\"bark@example.test\":{\"delivered\":\"no\","
                    + "\"smtpReply\":\"550 5.1.1 Mailbox does not exist.\"}}}]}");

            // Act and Assert: the outcome and the address, and nothing to undo.
            mockMvc.perform(send("/mail/messages", MAIL.formatted("bark@example.test")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.outcome").value("recipientRefused"))
                    .andExpect(jsonPath("$.data.refusedRecipients[0]").value("bark@example.test"))
                    .andExpect(jsonPath("$.data.undoToken").isEmpty());
        }

        @Test
        @DisplayName("At the limit of an hour the answer says so, names no address and has nothing to undo")
        void limitReached_isToldWithoutAnAddress() throws Exception {
            // Arrange: the server counts no more recipients.
            bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"final\","
                    + "\"deliveryStatus\":{\"berk@example.test\":{\"delivered\":\"no\","
                    + "\"smtpReply\":\"452 4.4.5 Rate limit exceeded, try again later.\"}}}]}");

            // Act and Assert: an outcome of its own.
            mockMvc.perform(send("/mail/messages", MAIL.formatted("berk@example.test")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.outcome").value("limitReached"))
                    .andExpect(jsonPath("$.data.refusedRecipients").isEmpty())
                    .andExpect(jsonPath("$.data.undoToken").isEmpty());
        }

        @Test
        @DisplayName("A line break in a recipient answers 422, so nothing can add a header")
        void lineBreakInRecipient_answers422() throws Exception {
            // Act and Assert: refused as a wrong field.
            mockMvc.perform(send("/mail/messages", MAIL.formatted("berk@example.test\\nBcc: eve@example.test")))
                    .andExpect(status().is(422));
        }
    }

    @Nested
    @DisplayName("POST /mail/messages/{mailId}/reply")
    class ReplyToMail {

        private static final String REPLY = "{\"sendId\":\"7b1d3c52-7a7e-4c3e-9a55-0d6c3a1f2b10\","
                + "\"text\":\"%s\",\"attachments\":[]}";

        @Test
        @DisplayName("A sent reply answers the undo")
        void sentReply_answersTheUndo() throws Exception {
            // Arrange: a mail from Can.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-inbox\":true},"
                    + "\"from\":[{\"email\":\"can@example.test\"}]}]}");

            // Act and Assert: the token that calls it back.
            mockMvc.perform(send("/mail/messages/own.m1/reply", REPLY.formatted("Hi")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.undoToken").isNotEmpty());
        }

        @Test
        @DisplayName("A reply goes to everybody only when the request says so")
        void replyAll_reachesTheOthers() throws Exception {
            // Arrange: a mail from Can, with Eve in Cc.
            String mail = "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-inbox\":true},"
                    + "\"from\":[{\"email\":\"can@example.test\"}],\"cc\":[{\"email\":\"eve@other.test\"}]}]}";
            bench.stalwart.answerMethod("Email/get", mail, mail);
            String toAll = REPLY.formatted("Hi").replace("]}", "],\"replyAll\":true}");

            // Act: answer without the choice, and then all.
            mockMvc.perform(send("/mail/messages/own.m1/reply", REPLY.formatted("Hi"))).andExpect(status().isOk());
            JsonNode plain = createdMail();
            mockMvc.perform(send("/mail/messages/own.m1/reply", toAll)).andExpect(status().isOk());

            // Assert: Eve gets only the second one.
            assertThat(plain.has("cc")).isFalse();
            assertThat(createdMail().path("cc").toString()).contains("eve@other.test");
        }

        /** The last mail that was handed to the mail server. */
        private JsonNode createdMail() {
            JsonNode created = null;
            for (JsonNode call : bench.stalwart.callsOf("Email/set")) {
                if (call.path("create").has("mail")) {
                    created = call.path("create").path("mail");
                }
            }
            return created;
        }

        @Test
        @DisplayName("An empty reply answers 422")
        void emptyReply_answers422() throws Exception {
            // Act and Assert: nothing to send.
            mockMvc.perform(send("/mail/messages/own.m1/reply", REPLY.formatted(" "))).andExpect(status().is(422));
        }

        @Test
        @DisplayName("A reply to a mail that is not there answers 404 with its code")
        void missingMail_answers404() throws Exception {
            // Arrange: no such mail.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[]}");

            // Act and Assert: the code of an unknown mail.
            mockMvc.perform(send("/mail/messages/own.m1/reply", REPLY.formatted("Hi")))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("MAIL_NOT_001"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"m1", "own.", "own.a b"})
        @DisplayName("An id without the form of a mail's id answers 422")
        void malformedId_answers422(String mailId) throws Exception {
            // Act and Assert: refused before anything reads or logs it.
            mockMvc.perform(send("/mail/messages/" + mailId + "/reply", REPLY.formatted("Hi")))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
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
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.id").value("blob-new"))
                    .andExpect(jsonPath("$.data.contentType").value("application/pdf"))
                    .andExpect(jsonPath("$.data.size").value(2));
        }

        @Test
        @DisplayName("A request without a file answers 422")
        void missingFile_answers422() throws Exception {
            // Act and Assert: the caller's mistake, not a failure of the server.
            mockMvc.perform(multipart("/mail/attachments")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, UUID.randomUUID()))
                    .andExpect(status().is(422))
                    .andExpect(jsonPath("$.error.code").value("MAIL_VAL_006"));
        }

        @Test
        @DisplayName("A file over the limit answers 413 with the code of every upload")
        void oversizedFile_answers413() throws Exception {
            // Arrange: a file that says it is one byte too large.
            MockMultipartFile file = new MockMultipartFile("file", "offer.pdf", "application/pdf", new byte[]{1}) {
                @Override
                public long getSize() {
                    return MailboxConstant.FILE_MAX_BYTES + 1;
                }
            };

            // Act and Assert: the code and the limit.
            mockMvc.perform(multipart("/mail/attachments").file(file)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, UUID.randomUUID()))
                    .andExpect(status().is(413))
                    .andExpect(jsonPath("$.error.code").value("GEN_API_008"))
                    .andExpect(jsonPath("$.error.errorValues.limitBytes").value(MailboxConstant.FILE_MAX_BYTES));
        }
    }
}
