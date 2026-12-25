package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// 3. Java SDK
import java.io.IOException;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.mapper.MailboxMapper;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.apps.mail.service.impl.MailboxQueryServiceImpl;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What the web app sends and gets when it reads mail, from the request to a stub mail server and back. The access
 * rule of the endpoints is not part of it: the access matrix test covers every handler.
 */
@DisplayName("The contract of reading mail")
class MailboxControllerContractTest {

    private MailTestBench bench;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        mockMvc = MockMvcBuilders.standaloneSetup(new MailboxController(new MailboxQueryServiceImpl(
                        bench.accessHelper, new MailboxMapper(), bench.mailClient, bench.loggingService),
                        bench.loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(bench.loggingService))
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
