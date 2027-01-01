package com.korur.oba.apps.kaya.dutyaction.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 2. Third-party
import tools.jackson.databind.exc.ValueInstantiationException;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionVerdictFixture;

/**
 * Purpose:
 * Pins which decisions the request of a verdict takes, and that no part of the verdict is ever printed with it.
 *
 * Bigger picture:
 * JSON readers can take a number as a position in a list, so a 0 could approve an action that nobody approved by name.
 * A record prints all its values by default, and what an agent sends may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@DisplayName("The request that gives a verdict on a proposed action")
class DutyActionVerdictRequestUnitTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Nested
    @DisplayName("Reading the decision that was sent")
    class Decision {

        @ParameterizedTest
        @EnumSource(DutyActionDecision.class)
        @DisplayName("Each decision is read by its exact name, together with the reason")
        void exactName_isRead(DutyActionDecision decision) {
            // Arrange: a reviewer sends the exact name of a decision and a reason.
            String body = """
                    {"decision": "%s", "reason": "%s"}
                    """.formatted(decision.name(), DutyActionVerdictFixture.REASON);

            // Act: the body is read.
            DutyActionVerdictRequest request = jsonMapper.readValue(body, DutyActionVerdictRequest.class);

            // Assert: the request holds what was sent.
            assertThat(request.decision()).isEqualTo(decision);
            assertThat(request.reason()).isEqualTo(DutyActionVerdictFixture.REASON);
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "1", "\"0\"", "\"approved\"", "\"MAYBE\""})
        @DisplayName("A number, a name in lower case and an unknown name are refused")
        void anythingButAnExactName_isRefused(String sentDecision) {
            // Arrange: a reviewer sends something that is not the exact name of a decision.
            String body = """
                    {"decision": %s, "reason": "%s"}
                    """.formatted(sentDecision, DutyActionVerdictFixture.REASON);

            // Act and Assert: the body can not be read as a verdict.
            assertThatThrownBy(() -> jsonMapper.readValue(body, DutyActionVerdictRequest.class))
                    .isInstanceOf(ValueInstantiationException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"{\"reason\": \"Sample\"}", "{\"decision\": null, \"reason\": \"Sample\"}"})
        @DisplayName("A decision that is left out or sent as null is read as missing")
        void missingDecision_isNull(String body) {
            // Act: a body without a decision is read.
            DutyActionVerdictRequest request = jsonMapper.readValue(body, DutyActionVerdictRequest.class);

            // Assert: the request holds no decision, and no default takes its place.
            assertThat(request.decision()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing the request for a log")
    class ToString {

        @Test
        @DisplayName("The description holds no decision or reason")
        void description_leavesOutEveryPart() {
            // Arrange: a request with a decision and a reason.
            DutyActionVerdictRequest request = new DutyActionVerdictRequest(DutyActionDecision.APPROVED,
                    DutyActionVerdictFixture.REASON);

            // Act: the request is described as a log line would print it.
            String description = request.toString();

            // Assert: the description is the name of the type and nothing else.
            assertThat(description).isEqualTo("DutyActionVerdictRequest");
        }
    }
}
