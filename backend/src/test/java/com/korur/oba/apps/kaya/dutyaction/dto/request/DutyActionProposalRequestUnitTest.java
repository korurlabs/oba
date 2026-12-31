package com.korur.oba.apps.kaya.dutyaction.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;
import com.korur.oba.apps.kaya.dutyaction.support.DutyActionProposalFixture;

/**
 * Purpose:
 * Pins that no part of a proposed action is ever printed with the request that carries it.
 *
 * Bigger picture:
 * A record prints all its values by default, and what an agent sends may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@DisplayName("The request that proposes an action")
class DutyActionProposalRequestUnitTest {

    @Nested
    @DisplayName("Describing the request for a log")
    class ToString {

        @Test
        @DisplayName("The description holds no kind, name, value, reason or expectation")
        void description_leavesOutEveryPart() {
            // Arrange: a request with a kind, a campaign, a note, a reason and an expectation.
            JsonNode values = JsonMapper.builder().build().valueToTree(DutyActionProposalFixture.sampleValues());
            DutyActionProposalRequest request = new DutyActionProposalRequest(DutyActionKind.ADS_CAMPAIGN_PAUSE.name(),
                    values, DutyActionProposalFixture.REASON, DutyActionProposalFixture.EXPECTATION);

            // Act: the request is described as a log line would print it.
            String description = request.toString();

            // Assert: the description is the name of the type and nothing else.
            assertThat(description).isEqualTo("DutyActionProposalRequest");
        }
    }
}
