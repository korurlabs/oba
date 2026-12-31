package com.korur.oba.apps.skills.agentwork.constant;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;

/**
 * Purpose:
 * Proves that the order in which queued runs are fired ranks every run kind.
 *
 * Bigger picture:
 * A kind missing from the order would sort before every other kind, so its runs would go ahead of the work a person
 * waits for.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
class AgentRunConstantUnitTest {

    @Nested
    @DisplayName("The order in which queued runs are fired")
    class FireOrder {

        @Test
        @DisplayName("Every run kind has exactly one place in the order")
        void everyRunKind_hasOnePlace() {
            // Act and Assert: the order holds each kind once and nothing else
            assertThat(AgentRunConstant.FIRE_ORDER).containsExactlyInAnyOrder(AgentRunKind.values());
        }

        @Test
        @DisplayName("The run of a duty is fired after every run on a ticket")
        void dutyRun_comesLast() {
            // Act and Assert: the duty run closes the order
            assertThat(AgentRunConstant.FIRE_ORDER).last().isEqualTo(AgentRunKind.DUTY);
        }
    }
}
