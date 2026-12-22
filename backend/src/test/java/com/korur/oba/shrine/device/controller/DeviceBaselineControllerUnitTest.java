package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Purpose:
 * The device baseline endpoints, dispatched through a standalone MockMvc with the real exception handler and bean
 * validation, so the status codes are those the API serves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device baseline endpoints")
class DeviceBaselineControllerUnitTest {

    private static final String PATH = "/device-baseline";

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceBaselineQueryService deviceBaselineQueryService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        mockMvc = MockMvcBuilders.standaloneSetup(new DeviceBaselineController(deviceBaselineQueryService,
                        loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    @Nested
    @DisplayName("Getting the device baseline")
    class GetBaseline {

        @Test
        @DisplayName("An ADMIN may read the baseline, and so may an OWNER")
        void handler_requiresAdmin() throws NoSuchMethodException {
            // Act: read the access rule of the handler.
            Method handler = DeviceBaselineController.class.getMethod("getBaseline", UUID.class);

            // Assert: the handler requires at least an ADMIN.
            assertThat(handler.getAnnotation(RequiredUserAccess.class).value())
                    .isEqualTo(OrganizationMemberRole.ADMIN);
        }

        @Test
        @DisplayName("The answer is the effective baseline of the organization in the header")
        void request_answersTheBaseline() throws Exception {
            // Arrange: the organization follows the defaults.
            when(deviceBaselineQueryService.getBaseline(organizationId))
                    .thenReturn(new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", null, null, null, null));

            // Act and Assert: the defaults come back without an editor.
            mockMvc.perform(get(PATH).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.screenLockSeconds").value(300))
                    .andExpect(jsonPath("$.data.minimumMacosVersion").value("14.0"))
                    .andExpect(jsonPath("$.data.updatedById").doesNotExist());
        }
    }
}
