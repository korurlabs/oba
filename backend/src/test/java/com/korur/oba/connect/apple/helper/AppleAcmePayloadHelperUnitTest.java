package com.korur.oba.connect.apple.helper;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

// 4. Internal
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewAccountRequest;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Reading a verified ACME payload")
class AppleAcmePayloadHelperUnitTest {

    private final AppleAcmePayloadHelper helper =
            new AppleAcmePayloadHelper(JsonMapper.builder().build(), new LoggingService());

    @Nested
    @DisplayName("readPayload")
    class ReadPayload {

        @Test
        @DisplayName("A JSON object reads into the record")
        void jsonObject_reads() {
            // Act
            AppleAcmeNewAccountRequest request =
                    helper.readPayload("{\"onlyReturnExisting\":true}", AppleAcmeNewAccountRequest.class);

            // Assert
            assertThat(request.onlyReturnExisting()).isTrue();
        }

        @Test
        @DisplayName("An empty or unreadable payload answers APL_API_009")
        void unreadable_isRefused() {
            // Act & Assert
            assertThatThrownBy(() -> helper.readPayload("", AppleAcmeNewAccountRequest.class))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_009");
            assertThatThrownBy(() -> helper.readPayload("[1", AppleAcmeNewAccountRequest.class))
                    .isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> helper.readPayload("null", AppleAcmeNewAccountRequest.class))
                    .isInstanceOf(BadRequestException.class);
        }
    }
}
