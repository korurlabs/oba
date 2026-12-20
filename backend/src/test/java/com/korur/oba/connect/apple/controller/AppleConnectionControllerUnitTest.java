package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * The Apple connection endpoints, dispatched through a standalone MockMvc with the real exception
 * handler, so the status codes, error codes and the download's headers are those the API serves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Apple connection endpoints")
class AppleConnectionControllerUnitTest {

    private static final String PATH = "/apple/connections";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        mockMvc = MockMvcBuilders.standaloneSetup(new AppleConnectionController(
                        appleConnectionQueryService, loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private AppleConnectionResponse aResponse() {
        return AppleConnectionResponse.builder()
                .id(connectionId)
                .status(AppleConnectionStatus.PENDING)
                .deviceCaNotAfter(Instant.parse("2046-12-20T09:30:00Z"))
                .profileSigningNotAfter(Instant.parse("2031-12-20T09:30:00Z"))
                .filevaultEscrowNotAfter(Instant.parse("2046-12-20T09:30:00Z"))
                .abmCertificateNotAfter(Instant.parse("2031-12-20T09:30:00Z"))
                .apnsRenewalPending(false)
                .createdAt(Instant.parse("2026-12-20T09:30:00Z"))
                .updatedAt(Instant.parse("2026-12-20T09:30:00Z"))
                .build();
    }

    @Test
    @DisplayName("Every handler is restricted to organization admins")
    void everyHandler_isRestrictedToAdmins() {
        // Arrange: the handler methods of the controller.
        Method[] methods = AppleConnectionController.class.getDeclaredMethods();
        int handlers = 0;

        // Act and Assert: each public handler asks for the admin role.
        for (Method method : methods) {
            if (!Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            RequiredUserAccess access = method.getAnnotation(RequiredUserAccess.class);
            assertThat(access).as(method.getName()).isNotNull();
            assertThat(access.value()).as(method.getName()).isEqualTo(OrganizationMemberRole.ADMIN);
            handlers++;
        }
        assertThat(handlers).isEqualTo(3);
    }

    @Nested
    @DisplayName("listConnections")
    class ListConnections {

        @Test
        @DisplayName("The organization's connection is listed")
        void connection_isListed() throws Exception {
            // Arrange: the organization has its connection.
            when(appleConnectionQueryService.listConnections(organizationId)).thenReturn(List.of(aResponse()));

            // Act and Assert: 200 with the one connection.
            mockMvc.perform(get(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(connectionId.toString()))
                    .andExpect(jsonPath("$.data[0].status").value("PENDING"));
        }
    }

    @Nested
    @DisplayName("getConnection")
    class GetConnection {

        @Test
        @DisplayName("The connection is answered without any key material")
        void connection_isAnsweredWithoutKeys() throws Exception {
            // Arrange: the organization has the connection.
            when(appleConnectionQueryService.getConnection(organizationId, connectionId)).thenReturn(aResponse());

            // Act and Assert: 200 with the connection's dates and no key field.
            mockMvc.perform(get(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID,
                            organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(connectionId.toString()))
                    .andExpect(jsonPath("$.data.deviceCaNotAfter").exists())
                    .andExpect(jsonPath("$.data.apnsRenewalPending").value(false))
                    .andExpect(jsonPath("$.data.abmKeyEncrypted").doesNotExist())
                    .andExpect(jsonPath("$.data.abmCertificate").doesNotExist());
        }

        @Test
        @DisplayName("A connection of another organization answers 404 APL_NOT_001")
        void connectionOfAnotherOrganization_answersNotFound() throws Exception {
            // Arrange: the service finds no such connection in the organization.
            when(appleConnectionQueryService.getConnection(organizationId, connectionId))
                    .thenThrow(new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND));

            // Act and Assert: 404 with the code.
            mockMvc.perform(get(PATH + "/" + connectionId).header(CommonConstant.HEADER_ORGANIZATION_ID,
                            organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("APL_NOT_001"));
        }
    }

    @Nested
    @DisplayName("getAbmCertificate")
    class GetAbmCertificate {

        @Test
        @DisplayName("The certificate is answered as a PEM file attachment")
        void certificate_isAnsweredAsPemAttachment() throws Exception {
            // Arrange: the connection's public certificate.
            when(appleConnectionQueryService.getAbmCertificate(organizationId, connectionId))
                    .thenReturn("abm-public-certificate\n");

            // Act and Assert: the file itself, as a PEM attachment.
            mockMvc.perform(get(PATH + "/" + connectionId + "/abm-certificate")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("application/x-pem-file"))
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"ulak-apple-business-certificate.pem\""))
                    .andExpect(content().string("abm-public-certificate\n"));
        }

        @Test
        @DisplayName("The certificate of another organization's connection answers 404 APL_NOT_001")
        void connectionOfAnotherOrganization_answersNotFound() throws Exception {
            // Arrange: the service finds no such connection in the organization.
            when(appleConnectionQueryService.getAbmCertificate(organizationId, connectionId))
                    .thenThrow(new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND));

            // Act and Assert: 404 with the code.
            mockMvc.perform(get(PATH + "/" + connectionId + "/abm-certificate")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("APL_NOT_001"));
        }
    }
}
