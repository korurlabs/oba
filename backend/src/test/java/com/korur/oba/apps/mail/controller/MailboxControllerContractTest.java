package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// 3. Java SDK
import java.io.IOException;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.converter.MailboxViewConverter;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.support.StalwartServerStub.StoredBlob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What the web app sends and gets when it reads mail, from the request to a stub mail server and back. The access
 * rule of the endpoints is not part of it: the access matrix test covers every handler.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 */
@DisplayName("The contract of reading mail")
class MailboxControllerContractTest {

    private MailTestBench bench;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        DefaultFormattingConversionService conversionService = new DefaultFormattingConversionService();
        conversionService.addConverter(new MailboxViewConverter());
        mockMvc = MockMvcBuilders.standaloneSetup(new MailboxController(bench.queryService,
                        bench.loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(bench.loggingService))
                .setConversionService(conversionService)
                .build();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private MockHttpServletRequestBuilder read(String path) {
        return get(path).header(CommonConstant.HEADER_ORGANIZATION_ID, UUID.randomUUID());
    }

    @Nested
    @DisplayName("GET /mail/messages")
    class ListMail {

        @Test
        @DisplayName("A row has the names and the lower-case values the web app reads")
        void inbox_answersRows() throws Exception {
            // Arrange: one mail.
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"from\":[{\"name\":\"Selin\","
                    + "\"email\":\"selin@out.test\"}],\"subject\":\"Offer\",\"preview\":\"Hello\","
                    + "\"keywords\":{\"$seen\":true,\"$answered\":true},\"receivedAt\":\"2026-12-24T09:00:00Z\"}]}");

            // Act and Assert: the whole answer.
            mockMvc.perform(read("/mail/messages").param("view", "inbox").param("search", "offer"))
                    .andExpect(status().isOk())
                    .andExpect(content().json("""
                            {"success":true,"data":{"items":[{"id":"own.m1","folder":"inbox","mailbox":null,
                              "contact":{"name":"Selin","address":"selin@out.test"},"isOutgoing":false,
                              "date":"2026-12-24T09:00:00Z","subject":"Offer","preview":"Hello",
                              "isUnread":false,"isBlocked":false,"answer":"replied"}],"hasOlder":false}}"""));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"limit=50", "view=outbox", "view=inbox&limit=0", "view=inbox&limit=101",
                "view=inbox&before=own"})
        @DisplayName("An unknown or missing view, a start that is no mail id and a wrong size are refused")
        void wrongQuery_answers422(String query) throws Exception {
            // Act and Assert: 422, and no mail is asked for.
            mockMvc.perform(read("/mail/messages?" + query))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertThat(bench.stalwart.requests()).isEmpty();
        }

        @Test
        @DisplayName("A search over 200 characters is refused")
        void longSearch_answers422() throws Exception {
            // Act and Assert: 422.
            mockMvc.perform(read("/mail/messages").param("view", "inbox").param("search", "x".repeat(201)))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        @Test
        @DisplayName("A shared mailbox the user is not in answers 404")
        void foreignMailbox_answers404() throws Exception {
            // Arrange: Berk shares nothing.
            bench.signIn(MailTestBench.BERK);

            // Act and Assert: not found, with the code of a mailbox.
            mockMvc.perform(read("/mail/messages").param("view", "info"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("STW_NOT_001"));
        }
    }

    @Nested
    @DisplayName("GET /mail/messages/{mailId}")
    class GetMail {

        @Test
        @DisplayName("The fields of the row and of the content stand side by side")
        void mail_answersOneFlatObject() throws Exception {
            // Arrange: a mail of text only.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-inbox\":true},"
                    + "\"subject\":\"Offer\",\"textBody\":[{\"partId\":\"1\",\"size\":5,\"type\":\"text/plain\"}],"
                    + "\"bodyValues\":{\"1\":{\"value\":\"Hello\"}}}]}");

            // Act and Assert: the names the web app reads.
            mockMvc.perform(read("/mail/messages/own.m1"))
                    .andExpect(status().isOk())
                    .andExpect(content().json("""
                            {"data":{"id":"own.m1","folder":"inbox","subject":"Offer","text":"Hello","html":null,
                              "hasBlockedImages":false,"isCut":false,"isAutomatic":false,"attachments":[],
                              "invitation":null}}"""));
        }

        @Test
        @DisplayName("showRemoteImages asks for the pictures on other servers")
        void showRemoteImages_showsThePictures() throws Exception {
            // Arrange: a mail with one.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-inbox\":true},"
                    + "\"htmlBody\":[{\"partId\":\"1\",\"size\":40,\"type\":\"text/html\"}],"
                    + "\"bodyValues\":{\"1\":{\"value\":\"<img src='https://t.test/a'>\"}}}]}");

            // Act and Assert: nothing is left out.
            mockMvc.perform(read("/mail/messages/own.m1").param("showRemoteImages", "true"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.hasBlockedImages").value(false));
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"Europe/Istanbul,200", "Istanbul,400"})
        @DisplayName("The user's time zone is an IANA name, and anything else is a bad request")
        void timeZone_isChecked(String zone, int status) throws Exception {
            // Arrange: a mail.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-inbox\":true}}]}");

            // Act and Assert: the status.
            mockMvc.perform(read("/mail/messages/own.m1").param("timeZone", zone)).andExpect(status().is(status));
        }

        @Test
        @DisplayName("A mail the user does not have answers 404")
        void unknownMail_answers404() throws Exception {
            // Arrange: the server knows no such mail.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[],\"notFound\":[\"m1\"]}");

            // Act and Assert: Mail's own code.
            mockMvc.perform(read("/mail/messages/own.m1"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("MAIL_NOT_001"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"m1", "own.", "own.a b", "own.\u0000"})
        @DisplayName("An id without the form of a mail's id answers 422")
        void malformedId_answers422(String mailId) throws Exception {
            // Act and Assert: refused before anything reads or logs it.
            mockMvc.perform(read("/mail/messages/" + mailId))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertThat(bench.stalwart.callsOf("Email/get")).isEmpty();
        }
    }

    @Nested
    @DisplayName("GET /mail/messages/{mailId}/attachments/{attachmentId}")
    class DownloadAttachment {

        @Test
        @DisplayName("A page sent as a file is saved, not opened")
        void htmlFile_isADownload() throws Exception {
            // Arrange: a file that would run in the browser.
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"mailboxIds\":{\"f-inbox\":true},"
                    + "\"attachments\":[{\"blobId\":\"b1\",\"name\":\"page.html\","
                    + "\"type\":\"text/html\",\"size\":2}]}]}");
            bench.stalwart.storeBlob(MailTestBench.AYLA_ACCOUNT, "b1", new StoredBlob("text/html", new byte[]{65, 66}));

            // Act and Assert: no content type to act on, and a name to save under.
            mockMvc.perform(read("/mail/messages/own.m1/attachments/b1"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", "application/octet-stream"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("Content-Disposition",
                            org.hamcrest.Matchers.startsWith("attachment;")))
                    .andExpect(content().bytes(new byte[]{65, 66}));
        }

        @ParameterizedTest
        @ValueSource(strings = {"m1/attachments/G1", "own.m1/attachments/a b", "own.m1/attachments/a.b"})
        @DisplayName("An id without the form of a mail's or a file's id answers 422")
        void malformedId_answers422(String path) throws Exception {
            // Act and Assert: refused before anything reads or logs it.
            mockMvc.perform(read("/mail/messages/" + path))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
    }

    @Nested
    @DisplayName("GET /mail/counts")
    class CountMail {

        @Test
        @DisplayName("The counts have the names the web app reads")
        void counts_answersFourNumbers() throws Exception {
            // Act and Assert: the numbers of the stub's folders.
            mockMvc.perform(read("/mail/counts"))
                    .andExpect(status().isOk())
                    .andExpect(content().json("{\"data\":{\"inbox\":4,\"later\":0,\"drafts\":2,\"blocked\":3}}"));
        }

        @Test
        @DisplayName("Without a mail server the answer is 503 with Mail's own code")
        void noServer_answers503() throws Exception {
            // Arrange: mail is off.
            bench.properties.setInternalUrl("");

            // Act and Assert: the web app can tell that mail is off.
            mockMvc.perform(read("/mail/counts"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error.code").value("MAIL_UPS_001"));
        }

        @Test
        @DisplayName("A sign-in the mail server finds expired answers 401")
        void expiredToken_answers401() throws Exception {
            // Arrange: the token ended.
            bench.signIn("expired");

            // Act and Assert: 401, so the web app renews the sign-in.
            mockMvc.perform(read("/mail/counts"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("GEN_AUT_001"));
        }
    }
}
