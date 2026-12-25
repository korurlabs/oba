package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailAccountSyncResponse;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.service.MailAccountQueueService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("The contract of the mail accounts of an organization")
class MailAccountControllerContractTest {

    private final UUID organizationId = UUID.randomUUID();
    private final MailAccountQueueService service = mock(MailAccountQueueService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MailAccountController(service,
            new LoggingService())).setControllerAdvice(new GlobalExceptionHandler(new LoggingService())).build();

    @Nested
    @DisplayName("POST /mail/accounts/sync")
    class SyncAccounts {

        @Test
        @DisplayName("It is accepted with the number of members")
        void members_areAccepted() throws Exception {
            // Arrange: 24 members.
            when(service.queueAccounts(eq(organizationId), any())).thenReturn(new MailAccountSyncResponse(24));

            // Act and Assert: it runs in the background.
            mockMvc.perform(post("/mail/accounts/sync").header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.queued").value(24));
        }

        @Test
        @DisplayName("An organization without a mail domain is told so")
        void noMailDomain_answers422() throws Exception {
            // Arrange: not set up.
            when(service.queueAccounts(eq(organizationId), any()))
                    .thenThrow(new ValidationException(ExceptionDomainMailError.VAL_NO_MAIL_DOMAIN));

            // Act and Assert: a code the web app knows.
            mockMvc.perform(post("/mail/accounts/sync").header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("MAIL_VAL_009"));
        }
    }
}
