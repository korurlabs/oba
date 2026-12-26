package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxDriveResponse;
import com.korur.oba.apps.mail.service.MailboxDriveService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
@DisplayName("The contract of saving a file of a mail in Drive")
class MailboxDriveControllerContractTest {

    private static final String PATH = "/mail/messages/own.m1/attachments/b1/drive";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID documentId = UUID.randomUUID();
    private final MailboxDriveService service = mock(MailboxDriveService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MailboxDriveController(service,
            new LoggingService())).setControllerAdvice(new GlobalExceptionHandler(new LoggingService())).build();

    @Nested
    @DisplayName("POST /mail/messages/{mailId}/attachments/{attachmentId}/drive")
    class SaveAttachment {

        @Test
        @DisplayName("A folder is passed on, and the answer names the document")
        void folder_isPassedOn() throws Exception {
            // Arrange: Drive takes it.
            UUID folderId = UUID.randomUUID();
            when(service.saveAttachment(eq(organizationId), any(), eq("own.m1"), eq("b1"), eq(folderId)))
                    .thenReturn(new MailboxDriveResponse(documentId));

            // Act and Assert: created.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"folderId\":\"" + folderId + "\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.documentId").value(documentId.toString()));
        }

        @Test
        @DisplayName("Without a folder the file goes to the root of the library")
        void noFolder_isTheRoot() throws Exception {
            // Arrange: Drive takes it.
            when(service.saveAttachment(eq(organizationId), any(), eq("own.m1"), eq("b1"), isNull()))
                    .thenReturn(new MailboxDriveResponse(documentId));

            // Act and Assert: created.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.documentId").value(documentId.toString()));
        }

        @Test
        @DisplayName("A folder that is no id is a bad request")
        void wrongFolder_answers400() throws Exception {
            // Act and Assert: refused before the mail server is asked.
            mockMvc.perform(post(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"folderId\":\"root\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"m1/attachments/b1", "own.m1/attachments/a.b"})
        @DisplayName("An id without the form of a mail's or a file's id answers 422")
        void malformedId_answers422(String path) throws Exception {
            // Act and Assert: refused before anything reads or logs it.
            mockMvc.perform(post("/mail/messages/" + path + "/drive")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId)
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
    }
}
