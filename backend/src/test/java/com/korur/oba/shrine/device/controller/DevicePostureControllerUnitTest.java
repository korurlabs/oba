package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.request.DevicePostureCheckRequest;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse.DevicePostureScoreResponse;
import com.korur.oba.shrine.device.service.DevicePostureQueryService;

/**
 * Purpose:
 * The posture endpoint as Cloudflare sees it: its request and answer in Cloudflare's exact shape, the organization
 * of the verified connection, and the refusal of a body Cloudflare would never send, an over-long field or a null
 * device included.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Cloudflare's posture endpoint")
class DevicePostureControllerUnitTest {

    private static final String PATH = "/ulak/cloudflare/posture";
    private static final CloudflarePosturePrincipal CALLER = new CloudflarePosturePrincipal(UUID.randomUUID(),
            UUID.randomUUID(), "korur.cloudflareaccess.com", "a".repeat(64));

    @Mock
    private DevicePostureQueryService devicePostureQueryService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        mockMvc = MockMvcBuilders.standaloneSetup(new DevicePostureController(devicePostureQueryService, loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(CALLER, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Nested
    @DisplayName("Answering Cloudflare's posture request")
    class CheckDevices {

        @Test
        @DisplayName("Cloudflare's body is read and the scores are answered raw, in Cloudflare's shape")
        void cloudflareBody_isAnsweredInCloudflareShape() throws Exception {
            // Arrange: two scores, one for a known Mac and one for an unknown device.
            Map<String, DevicePostureScoreResponse> scores = new LinkedHashMap<>();
            scores.put("cf-1", new DevicePostureScoreResponse("3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8", 100));
            scores.put("cf-2", new DevicePostureScoreResponse("", 0));
            when(devicePostureQueryService.checkDevices(eq(CALLER.organizationId()), any()))
                    .thenReturn(new DevicePostureCheckResponse(scores));
            String body = "{\"devices\":[{\"device_id\":\"cf-1\",\"email\":\"a@korur.com\",\"serial_number\":"
                    + "\"C02A\",\"mac_address\":\"\",\"virtual_ipv4\":\"100.96.0.1\",\"hostname\":\"mac-a\"},"
                    + "{\"device_id\":\"cf-2\",\"email\":\"\",\"serial_number\":\"\",\"mac_address\":\"\","
                    + "\"virtual_ipv4\":\"\",\"hostname\":\"\"}]}";

            // Act and Assert: exactly the result object, no envelope.
            mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk())
                    .andExpect(content().json("{\"result\":{\"cf-1\":{\"s2s_id\":"
                            + "\"3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8\",\"score\":100},"
                            + "\"cf-2\":{\"s2s_id\":\"\",\"score\":0}}}", true));

            // Assert: scored within the connection's organization, with both devices read.
            ArgumentCaptor<DevicePostureCheckRequest> request = ArgumentCaptor.forClass(DevicePostureCheckRequest.class);
            verify(devicePostureQueryService).checkDevices(eq(CALLER.organizationId()), request.capture());
            assertThat(request.getValue().devices()).extracting("deviceId", "serialNumber")
                    .containsExactly(tuple("cf-1", "C02A"),
                            tuple("cf-2", ""));
        }

        @Test
        @DisplayName("More than 1000 devices answer 422 GEN_VAL_001")
        void tooManyDevices_isRefusedWith422() throws Exception {
            // Arrange: 1001 devices.
            StringBuilder body = new StringBuilder("{\"devices\":[");
            for (int index = 0; index <= 1000; index++) {
                body.append("{\"device_id\":\"cf-").append(index).append("\",\"serial_number\":\"C02\"},");
            }
            body.setLength(body.length() - 1);
            body.append("]}");

            // Act and Assert: refused.
            mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(content().string(containsString("GEN_VAL_001")));
            verifyNoInteractions(devicePostureQueryService);
        }

        @Test
        @DisplayName("A device without its device id answers 422 GEN_VAL_001")
        void deviceWithoutId_isRefusedWith422() throws Exception {
            // Act and Assert: a device with a serial number but no device id.
            mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"devices\":[{\"serial_number\":\"C02A\"}]}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(content().string(containsString("GEN_VAL_001")));
            verifyNoInteractions(devicePostureQueryService);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.shrine.device.controller.DevicePostureControllerUnitTest#invalidDeviceBodies")
        @DisplayName("An over-long device id, an over-long serial number or a null device answers 422 GEN_VAL_001")
        void invalidDevice_isRefusedWith422(String scenario, String body) throws Exception {
            // Arrange: the body of the scenario, given by the method source.

            // Act and Assert: refused before any scoring.
            mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(content().string(containsString("GEN_VAL_001")));
            verifyNoInteractions(devicePostureQueryService);
        }

        @Test
        @DisplayName("A body without the devices list answers 422 GEN_VAL_001")
        void missingDevices_isRefusedWith422() throws Exception {
            // Act and Assert: an empty object.
            mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(content().string(containsString("GEN_VAL_001")));
            verifyNoInteractions(devicePostureQueryService);
        }

        @Test
        @DisplayName("A body that is not JSON answers 400")
        void malformedBody_isRefusedWith400() throws Exception {
            // Act and Assert: a truncated document.
            mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"devices\":["))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(devicePostureQueryService);
        }
    }

    // Bodies Cloudflare would never send: a field above its bound, or a null in the device list.
    static List<Arguments> invalidDeviceBodies() {
        return List.of(
                Arguments.of("device id of 65 characters",
                        "{\"devices\":[{\"device_id\":\"" + "a".repeat(65) + "\",\"serial_number\":\"C02A\"}]}"),
                Arguments.of("serial number of 65 characters",
                        "{\"devices\":[{\"device_id\":\"cf-1\",\"serial_number\":\"" + "C".repeat(65) + "\"}]}"),
                Arguments.of("null device", "{\"devices\":[null]}"));
    }
}
